package com.mongbyeol.pet

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 구글시트(Apps Script 웹 앱) 공유.
 * 목록·이름 같은 정보는 시트에, 그림은 구글 드라이브에 저장되고 웹 버전과 같은 서버를 쓴다.
 * 주소를 아는 사람은 누구나 고칠 수 있다. (설정 방법: google/SETUP.md)
 * 네트워크 호출은 반드시 백그라운드 스레드에서 한다.
 */
object Cloud {
    private class Listing(val seeded: Boolean, val chars: List<Remote>)
    private class Remote(val id: String, val kind: String, val name: String, val removeBg: Boolean, val strength: Int, val imgRev: Long)

    private fun call(url: String, post: String?): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                if (post != null) {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "text/plain;charset=utf-8")
                    outputStream.use { it.write(post.toByteArray(Charsets.UTF_8)) }
                }
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun get(base: String, vararg kv: Pair<String, String>): JSONObject? {
        val q = kv.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
        return call(base + (if (base.contains("?")) "&" else "?") + q, null)
    }

    private fun post(base: String, body: JSONObject): JSONObject? = call(base, body.toString())

    private fun list(url: String): Listing? {
        val r = get(url, "action" to "list") ?: return null
        if (!r.optBoolean("ok")) return null
        val a = r.optJSONArray("chars")
        val out = ArrayList<Remote>()
        if (a != null) for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Remote(o.getString("id"), o.getString("kind"), o.optString("name", "캐릭터"),
                o.optBoolean("removeBg", true), o.optInt("strength", 35), o.optLong("imgRev", 0L)))
        }
        return Listing(r.optBoolean("seeded"), out)
    }

    private fun getImg(url: String, id: String, kind: String): ByteArray? {
        val r = get(url, "action" to "img", "id" to id, "kind" to kind) ?: return null
        if (!r.optBoolean("ok")) return null
        val data = r.optString("data")
        val i = data.indexOf(',')
        if (i < 0) return null
        return try { Base64.decode(data.substring(i + 1), Base64.DEFAULT) } catch (e: Exception) { null }
    }

    private fun putImg(url: String, id: String, kind: String, bytes: ByteArray): Long? {
        val data = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        val r = post(url, JSONObject().put("action", "putImg").put("id", id).put("kind", kind).put("data", data)) ?: return null
        return if (r.optBoolean("ok")) r.optLong("imgRev", 0L) else null
    }

    private fun upsert(url: String, c: Chara): Boolean {
        val ch = JSONObject().put("id", c.id).put("kind", c.kind).put("name", c.name)
            .put("removeBg", c.removeBg).put("strength", c.strength)
        return post(url, JSONObject().put("action", "upsert").put("char", ch))?.optBoolean("ok") == true
    }

    /** 주소로 서버에 닿는지 확인 */
    fun reachable(url: String): Boolean = list(url) != null

    /** 이 폰의 캐릭터 정보(와 그림)를 서버에 올린다 */
    fun pushChar(ctx: Context, c: Chara, withImg: Boolean, withOrig: Boolean): Boolean {
        val s = Settings(ctx)
        val url = s.cloudUrl
        if (url.isBlank()) return true
        if (!upsert(url, c)) return false
        if (c.kind == "custom" && withImg) {
            val out = CustomChar.readOut(ctx, c.id)
            if (out != null) {
                val rev = putImg(url, c.id, "out", out) ?: return false
                if (rev > 0) s.setImgRev(c.id, rev)
            }
            if (withOrig) {
                val o = CustomChar.readOrig(ctx, c.id)
                if (o != null) putImg(url, c.id, "orig", o) ?: return false
            }
        }
        return true
    }

    fun pushRemove(ctx: Context, id: String): Boolean {
        val url = Settings(ctx).cloudUrl
        if (url.isBlank()) return true
        return post(url, JSONObject().put("action", "remove").put("id", id))?.optBoolean("ok") == true
    }

    /** 원본 사진이 이 폰에 없으면 서버에서 받아 온다 (배경 제거 강도를 다시 조절할 때 필요) */
    fun fetchOrigIfMissing(ctx: Context, id: String) {
        val url = Settings(ctx).cloudUrl
        if (url.isBlank() || CustomChar.readOrig(ctx, id) != null) return
        getImg(url, id, "orig")?.let { CustomChar.writeOrig(ctx, id, it) }
    }

    /**
     * 서버의 목록을 가져와 이 폰과 맞춘다. 바뀐 게 있으면 true.
     * 보이기/숨기기 스위치는 각자 폰의 설정을 그대로 둔다.
     * 처음 연결해서 서버가 비어 있으면 이 폰의 캐릭터를 올린다.
     */
    fun sync(ctx: Context): Boolean {
        val s = Settings(ctx)
        val url = s.cloudUrl
        if (url.isBlank()) return false
        val r = list(url) ?: return false
        if (!r.seeded) {
            for (c in s.chars) pushChar(ctx, c, withImg = true, withOrig = true)
            return false
        }
        val old = s.chars
        val oldById = old.associateBy { it.id }
        val merged = r.chars.map {
            Chara(it.id, it.kind, it.name, oldById[it.id]?.show ?: true, it.removeBg, it.strength)
        }
        var changed = merged != old
        s.chars = merged
        for (o in old) if (merged.none { it.id == o.id }) {
            CustomChar.delete(ctx, o.id)
            changed = true
        }
        for (c in r.chars) {
            if (c.kind != "custom" || c.imgRev <= 0L) continue
            if (s.imgRev(c.id) == c.imgRev && CustomChar.has(ctx, c.id)) continue
            val bytes = getImg(url, c.id, "out") ?: continue
            CustomChar.writeOut(ctx, c.id, bytes)
            s.setImgRev(c.id, c.imgRev)
            changed = true
        }
        CustomChar.loadAll(ctx, merged)
        return changed
    }
}
