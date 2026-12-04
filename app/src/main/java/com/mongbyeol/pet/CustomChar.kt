package com.mongbyeol.pet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * 사용자가 올린 사진을 분석해서 캐릭터로 만든다.
 * 1) 사진을 읽고 방향(EXIF)을 바로잡아 작게 줄여 저장
 * 2) 가장자리 색을 배경으로 보고 바깥쪽부터 지워 투명하게 만든다 (이미 투명한 PNG면 그대로 둔다)
 * 3) 남은 부분만 잘라내어 캐릭터 이미지로 저장
 * 4) 대표 색을 뽑아 말풍선 테두리 색으로 쓴다
 * 모든 처리는 폰 안에서만 이루어지고 밖으로 나가지 않는다.
 */
/** 캐릭터 한 명의 그림 + 대표 색 */
class Sprite(val bmp: Bitmap, val tint: Int)

object CustomChar {
    private const val MAX_ORIG = 640
    private const val MAX_OUT = 512
    private val cache = HashMap<String, Sprite>()

    private fun origFile(ctx: Context, id: String) = File(ctx.filesDir, "orig_$id.png")
    private fun outFile(ctx: Context, id: String) = File(ctx.filesDir, "char_$id.png")

    fun has(ctx: Context, id: String): Boolean = outFile(ctx, id).exists()

    // 공유(구글시트) 동기화용: 파일을 그대로 읽고 쓴다
    fun readOut(ctx: Context, id: String): ByteArray? = outFile(ctx, id).takeIf { it.exists() }?.readBytes()
    fun readOrig(ctx: Context, id: String): ByteArray? = origFile(ctx, id).takeIf { it.exists() }?.readBytes()
    fun writeOut(ctx: Context, id: String, bytes: ByteArray) { outFile(ctx, id).writeBytes(bytes) }
    fun writeOrig(ctx: Context, id: String, bytes: ByteArray) { origFile(ctx, id).writeBytes(bytes) }
    fun sprite(id: String): Sprite? = cache[id]

    /** 저장된 캐릭터 그림을 불러온다 */
    fun load(ctx: Context, id: String): Sprite? {
        val f = outFile(ctx, id)
        if (!f.exists()) { cache.remove(id); return null }
        val b = BitmapFactory.decodeFile(f.path)
        if (b == null) { cache.remove(id); return null }
        val sp = Sprite(b, dominantColor(b))
        cache[id] = sp
        return sp
    }

    fun loadAll(ctx: Context, list: List<Chara>) {
        for (c in list) if (c.kind == "custom") load(ctx, c.id)
    }

    fun delete(ctx: Context, id: String) {
        origFile(ctx, id).delete()
        outFile(ctx, id).delete()
        cache.remove(id)
    }

    /** 고른 사진을 읽어 원본(축소본)으로 저장. 성공하면 true */
    fun importUri(ctx: Context, id: String, uri: Uri): Boolean {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return false
            var sample = 1
            while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= MAX_ORIG) sample *= 2
            val real = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, real) }
                ?: return false
            bmp = rotateByExif(ctx, uri, bmp)
            bmp = fit(bmp, MAX_ORIG)
            FileOutputStream(origFile(ctx, id)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun rotateByExif(ctx: Context, uri: Uri, bmp: Bitmap): Bitmap {
        return try {
            val o = ctx.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: return bmp
            val m = Matrix()
            when (o) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                else -> return bmp
            }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        } catch (e: Exception) {
            bmp
        }
    }

    private fun fit(b: Bitmap, max: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= max) return b
        val sc = max.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * sc).toInt().coerceAtLeast(1), (b.height * sc).toInt().coerceAtLeast(1), true)
    }

    /**
     * 저장된 원본으로 캐릭터를 다시 만든다.
     * @param removeBg 배경 자동 제거 여부, @param strength 1~100 (클수록 더 많이 지움)
     */
    fun process(ctx: Context, id: String, removeBg: Boolean, strength: Int): Boolean {
        return try {
            val src = BitmapFactory.decodeFile(origFile(ctx, id).path) ?: return false
            val w = src.width
            val h = src.height
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            if (removeBg && !alreadyTransparent(px, w, h)) removeBackground(px, w, h, strength)

            var minX = w; var minY = h; var maxX = -1; var maxY = -1
            for (y in 0 until h) for (x in 0 until w) {
                if ((px[y * w + x] ushr 24) > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
            if (maxX < minX || maxY < minY) { minX = 0; minY = 0; maxX = w - 1; maxY = h - 1 }
            val padX = ((maxX - minX) * 0.02f).toInt() + 1
            val padY = ((maxY - minY) * 0.02f).toInt() + 1
            minX = (minX - padX).coerceAtLeast(0)
            minY = (minY - padY).coerceAtLeast(0)
            maxX = (maxX + padX).coerceAtMost(w - 1)
            maxY = (maxY + padY).coerceAtMost(h - 1)

            val full = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            var out = Bitmap.createBitmap(full, minX, minY, maxX - minX + 1, maxY - minY + 1)
            out = fit(out, MAX_OUT)
            FileOutputStream(outFile(ctx, id)).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            load(ctx, id)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun alreadyTransparent(px: IntArray, w: Int, h: Int): Boolean {
        val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        return corners.count { (it ushr 24) < 200 } >= 3
    }

    private fun removeBackground(px: IntArray, w: Int, h: Int, strength: Int) {
        // 네 모서리 색의 평균을 배경색으로 본다
        val cs = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        val br = cs.sumOf { Color.red(it) } / 4
        val bg = cs.sumOf { Color.green(it) } / 4
        val bb = cs.sumOf { Color.blue(it) } / 4
        val th = (strength.coerceIn(1, 100) * 2.2f).let { it * it }

        fun near(i: Int): Boolean {
            val c = px[i]
            val dr = Color.red(c) - br
            val dg = Color.green(c) - bg
            val db = Color.blue(c) - bb
            return dr * dr + dg * dg + db * db <= th
        }

        val removed = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        fun push(i: Int) {
            if (!removed[i] && near(i)) {
                removed[i] = true
                queue[tail++] = i
            }
        }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            if (x > 0) push(i - 1)
            if (x < w - 1) push(i + 1)
            if (y > 0) push(i - w)
            if (y < h - 1) push(i + w)
        }
        // 경계는 살짝 반투명하게 (계단 현상 완화)
        val edge = ArrayList<Int>()
        for (i in px.indices) {
            if (removed[i]) continue
            val x = i % w
            val y = i / w
            val touch = (x > 0 && removed[i - 1]) || (x < w - 1 && removed[i + 1]) ||
                (y > 0 && removed[i - w]) || (y < h - 1 && removed[i + w])
            if (touch) edge.add(i)
        }
        for (i in px.indices) if (removed[i]) px[i] = 0
        for (i in edge) px[i] = (px[i] and 0x00FFFFFF) or (160 shl 24)
    }

    /** 불투명한 부분의 평균 색을 밝게 만들어 대표 색으로 */
    private fun dominantColor(b: Bitmap): Int {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var r = 0L; var g = 0L; var bl = 0L; var n = 0L
        var i = 0
        while (i < px.size) {
            val c = px[i]
            if ((c ushr 24) > 200) {
                r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
            }
            i += 4
        }
        if (n == 0L) return Color.parseColor("#CDBFFF")
        val ar = (r / n).toInt(); val ag = (g / n).toInt(); val ab = (bl / n).toInt()
        // 흰색과 섞어 부드럽게
        return Color.rgb((ar * 0.65f + 255 * 0.35f).toInt(), (ag * 0.65f + 255 * 0.35f).toInt(), (ab * 0.65f + 255 * 0.35f).toInt())
    }
}
