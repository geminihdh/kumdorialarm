package com.mongbyeol.pet

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** 캐릭터 한 명. kind: "cloud"(몽실이) / "star"(별콩이) / "custom"(내 사진) */
data class Chara(
    val id: String,
    var kind: String,
    var name: String,
    var show: Boolean = true,
    var removeBg: Boolean = true,
    var strength: Int = 35,
)

fun defaultChars(): List<Chara> = listOf(
    Chara("cloud", "cloud", "몽실이"),
    Chara("star", "star", "별콩이"),
)

/** 앱 설정 저장소 (SharedPreferences) */
class Settings(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("pet", Context.MODE_PRIVATE)

    /** 캐릭터 목록 (기본 캐릭터 + 내가 만든 캐릭터). 여러 개 추가·삭제·교체 가능 */
    var chars: List<Chara>
        get() {
            val raw = p.getString("chars", null) ?: return defaultChars()
            return try {
                val a = JSONArray(raw)
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    Chara(
                        o.getString("id"), o.getString("kind"), o.optString("name", "캐릭터"),
                        o.optBoolean("show", true), o.optBoolean("removeBg", true), o.optInt("strength", 35),
                    )
                }
            } catch (e: Exception) { defaultChars() }
        }
        set(v) {
            val a = JSONArray()
            for (c in v) a.put(JSONObject().put("id", c.id).put("kind", c.kind).put("name", c.name)
                .put("show", c.show).put("removeBg", c.removeBg).put("strength", c.strength))
            p.edit().putString("chars", a.toString()).apply()
        }

    /** 구글시트 공유(Apps Script 웹 앱) 주소. 비어 있으면 이 폰에만 저장 */
    var cloudUrl: String
        get() = p.getString("cloudUrl", "") ?: ""
        set(v) { p.edit().putString("cloudUrl", v.trim()).apply() }

    /** 공유 서버에서 받아 둔 그림의 버전 */
    fun imgRev(id: String): Long = p.getLong("rev_$id", 0L)
    fun setImgRev(id: String, v: Long) { p.edit().putLong("rev_$id", v).apply() }

    /** 캐릭터 크기(dp) */
    var sizeDp: Int
        get() = p.getInt("sizeDp", 96)
        set(v) { p.edit().putInt("sizeDp", v).apply() }

    /** 투명도 30~100(%) */
    var opacity: Int
        get() = p.getInt("opacity", 100)
        set(v) { p.edit().putInt("opacity", v).apply() }

    /** 움직임 세기 0=차분 1=보통 2=활발 */
    var motion: Int
        get() = p.getInt("motion", 1)
        set(v) { p.edit().putInt("motion", v).apply() }

    var workStart: String
        get() = p.getString("workStart", "09:00") ?: "09:00"
        set(v) { p.edit().putString("workStart", v).apply() }

    var workEnd: String
        get() = p.getString("workEnd", "18:00") ?: "18:00"
        set(v) { p.edit().putString("workEnd", v).apply() }

    /** 주말에는 쉬기(잠자기) */
    var weekendRest: Boolean
        get() = p.getBoolean("weekendRest", false)
        set(v) { p.edit().putBoolean("weekendRest", v).apply() }

    /** 화면을 켠 뒤 / 마지막 터치 뒤 N분이 지나면 졸기. 0이면 끔 */
    var idleMin: Int
        get() = p.getInt("idleMin", 10)
        set(v) { p.edit().putInt("idleMin", v).apply() }

    var captions: Boolean
        get() = p.getBoolean("captions", true)
        set(v) { p.edit().putBoolean("captions", v).apply() }

    /** 폰을 켤 때 자동 시작 */
    var startup: Boolean
        get() = p.getBoolean("startup", false)
        set(v) { p.edit().putBoolean("startup", v).apply() }

    fun posX(id: String): Int = p.getInt("x_$id", -1)
    fun posY(id: String): Int = p.getInt("y_$id", -1)
    fun savePos(id: String, x: Int, y: Int) {
        p.edit().putInt("x_$id", x).putInt("y_$id", y).apply()
    }
    fun resetPos() {
        val e = p.edit()
        for (k in p.all.keys) if (k.startsWith("x_") || k.startsWith("y_")) e.remove(k)
        e.apply()
    }

    /** 지금이 근무(깨어 있는) 시간인지 */
    fun isWorkTime(): Boolean {
        val cal = Calendar.getInstance()
        if (weekendRest) {
            val d = cal.get(Calendar.DAY_OF_WEEK)
            if (d == Calendar.SATURDAY || d == Calendar.SUNDAY) return false
        }
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val s = parseClock(workStart)
        val e = parseClock(workEnd)
        return if (s <= e) now in s until e else (now >= s || now < e)
    }

    companion object {
        fun parseClock(s: String): Int {
            val a = s.split(":")
            val h = (a.getOrNull(0)?.trim()?.toIntOrNull() ?: 0).coerceIn(0, 23)
            val m = (a.getOrNull(1)?.trim()?.toIntOrNull() ?: 0).coerceIn(0, 59)
            return h * 60 + m
        }
        fun fmtClock(min: Int): String = "%02d:%02d".format(min / 60, min % 60)
    }
}
