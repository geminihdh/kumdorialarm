package com.mongbyeol.pet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 오리지널 캐릭터 2종: 몽실이(구름), 별콩이(별) */
enum class Pet(val label: String) { CLOUD("몽실이"), STAR("별콩이"), CUSTOM("내 캐릭터") }

enum class Mood { WORK, SLEEP, JUMP, ANGRY }

/** 캐릭터를 코드로 직접 그린다 (이미지 파일 없음) */
object Painter {
    private val INK = Color.parseColor("#3B3355")
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val rect = RectF()

    private fun circle(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int = 255) {
        fill.color = color
        fill.alpha = alpha
        c.drawCircle(x, y, r, fill)
        fill.alpha = 255
    }

    /**
     * @param t 경과 시간(초), p 점프/화남 진행도 0..1, cx/cy 캐릭터 상자 중심, s 상자 크기, amp 움직임 세기
     */
    /** 사용자가 올린 사진으로 만든 캐릭터 (없으면 null) */
    @Volatile var custom: Bitmap? = null
    /** 사진에서 뽑아낸 대표 색 (말풍선 테두리에 사용) */
    @Volatile var tint: Int = Color.parseColor("#CDBFFF")
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun drawCustom(c: Canvas, mood: Mood, t: Float, p: Float, cx: Float, cy: Float, s: Float, amp: Float) {
        val bmp = custom ?: return
        val box = s * 0.95f
        val sc = minOf(box / bmp.width, box / bmp.height)
        val dw = bmp.width * sc
        val dh = bmp.height * sc
        val r = s * 0.30f
        val baseY = cy + s * 0.46f          // 발이 닿는 바닥
        var dx = 0f
        var dy = 0f
        var sx = 1f
        var sy = 1f
        var rot = 0f
        var tintRed = false
        when (mood) {
            Mood.WORK -> {
                dy = sin(t * 7f) * s * 0.01f * amp
                sx = 1f + sin(t * 3f) * 0.012f * amp
            }
            Mood.SLEEP -> {
                val b = sin(t * 1.8f) * 0.035f * amp
                sy = 0.94f + b
                sx = 1.03f - b * 0.6f
                rot = sin(t * 0.9f) * 5f * amp + 6f
            }
            Mood.JUMP -> {
                dy = -sin(PI.toFloat() * p) * s * 0.28f * amp.coerceAtLeast(0.6f)
                val sq = if (p < 0.12f || p > 0.88f) 0.88f else 1.06f
                sy = sq
                sx = 2f - sq
            }
            Mood.ANGRY -> {
                dx = sin(t * 45f) * s * 0.012f
                tintRed = true
            }
        }
        c.save()
        c.translate(cx + dx, baseY + dy)
        c.rotate(rot)
        c.scale(sx, sy)
        bmpPaint.colorFilter = if (tintRed)
            android.graphics.PorterDuffColorFilter(Color.argb(90, 255, 60, 60), android.graphics.PorterDuff.Mode.SRC_ATOP)
        else if (mood == Mood.SLEEP)
            android.graphics.PorterDuffColorFilter(Color.argb(40, 40, 40, 90), android.graphics.PorterDuff.Mode.SRC_ATOP)
        else null
        rect.set(-dw / 2f, -dh, dw / 2f, 0f)
        c.drawBitmap(bmp, null, rect, bmpPaint)
        bmpPaint.colorFilter = null
        if (mood == Mood.WORK) {
            c.translate(0f, -r * 1.0f)
            drawLaptop(c, t, r, Color.WHITE, tint)
        }
        c.restore()
        drawEffects(c, mood, t, p, cx + dx, baseY + dy - dh * 0.55f, r.coerceAtLeast(dh * 0.3f), s)
    }

    fun draw(c: Canvas, pet: Pet, mood: Mood, t: Float, p: Float, cx: Float, cy: Float, s: Float, amp: Float) {
        if (pet == Pet.CUSTOM) {
            drawCustom(c, mood, t, p, cx, cy, s, amp)
            return
        }
        val r = s * 0.30f
        var x = cx
        var y = cy + r * 0.10f
        var sx = 1f
        var sy = 1f
        when (mood) {
            Mood.WORK -> {
                y += sin(t * 7f) * s * 0.008f * amp
                sx = 1f + sin(t * 3f) * 0.012f * amp
            }
            Mood.SLEEP -> {
                val b = sin(t * 1.8f) * 0.035f * amp
                sy = 1f + b
                sx = 1f - b * 0.6f
                y += r * 0.12f
            }
            Mood.JUMP -> {
                val h = sin(PI.toFloat() * p)
                y -= h * s * 0.28f * amp.coerceAtLeast(0.6f)
                val sq = if (p < 0.12f || p > 0.88f) 0.88f else 1.06f
                sy = sq
                sx = 2f - sq
            }
            Mood.ANGRY -> x += sin(t * 45f) * s * 0.012f
        }

        c.save()
        c.translate(x, y)
        c.scale(sx, sy)

        // 발 (일할 때는 노트북에 가려짐)
        val bodyCol = if (pet == Pet.CLOUD) Color.parseColor("#CDE8FF") else Color.parseColor("#FFE27A")
        val outCol = if (pet == Pet.CLOUD) Color.parseColor("#7FB2E8") else Color.parseColor("#E8B53A")
        val sw = r * 0.08f
        if (mood != Mood.WORK) {
            for (side in intArrayOf(-1, 1)) {
                rect.set(side * r * 0.42f - r * 0.2f, r * 0.88f, side * r * 0.42f + r * 0.2f, r * 1.12f)
                fill.color = outCol
                c.drawOval(rect, fill)
            }
        }

        if (pet == Pet.CLOUD) drawCloud(c, r, bodyCol, outCol, sw) else drawStar(c, r, bodyCol, outCol, sw)

        // 팔
        if (mood != Mood.WORK) {
            val ay = if (mood == Mood.JUMP) -r * 0.1f else r * 0.35f
            for (side in intArrayOf(-1, 1)) {
                val ax = side * r * (if (pet == Pet.CLOUD) 1.12f else 1.0f)
                circle(c, ax, ay, r * 0.2f, outCol)
                circle(c, ax, ay, r * 0.15f, bodyCol)
            }
        }

        drawFace(c, mood, t, r)

        if (mood == Mood.WORK) drawLaptop(c, t, r, bodyCol, outCol)
        c.restore()

        drawEffects(c, mood, t, p, x, y, r, s)
    }

    private fun drawCloud(c: Canvas, r: Float, body: Int, out: Int, sw: Float) {
        val bumps = arrayOf(
            floatArrayOf(0f, 0.05f, 1.0f),
            floatArrayOf(-0.8f, 0.1f, 0.62f),
            floatArrayOf(0.8f, 0.1f, 0.62f),
            floatArrayOf(-0.42f, -0.62f, 0.66f),
            floatArrayOf(0.42f, -0.66f, 0.62f),
        )
        for (b in bumps) circle(c, b[0] * r, b[1] * r, b[2] * r + sw, out)
        for (b in bumps) circle(c, b[0] * r, b[1] * r, b[2] * r, body)
        // 배 쪽 하이라이트
        fill.color = Color.WHITE
        fill.alpha = 110
        rect.set(-r * 0.55f, r * 0.35f, r * 0.55f, r * 0.85f)
        c.drawOval(rect, fill)
        fill.alpha = 255
    }

    private fun drawStar(c: Canvas, r: Float, body: Int, out: Int, sw: Float) {
        val big = r * 1.32f
        path.reset()
        for (i in 0 until 10) {
            val a = -PI.toFloat() / 2f + i * PI.toFloat() / 5f
            val rad = if (i % 2 == 0) big else big * 0.58f
            val px = cos(a) * rad
            val py = sin(a) * rad + r * 0.08f
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        val eff = CornerPathEffect(r * 0.42f)
        fill.pathEffect = eff
        stroke.pathEffect = eff
        fill.color = body
        c.drawPath(path, fill)
        stroke.color = out
        stroke.strokeWidth = sw * 1.4f
        c.drawPath(path, stroke)
        fill.pathEffect = null
        stroke.pathEffect = null
    }

    private fun drawFace(c: Canvas, mood: Mood, t: Float, r: Float) {
        val fy = r * 0.12f
        val er = r * 0.10f
        val ex = r * 0.34f
        stroke.color = INK
        stroke.strokeWidth = r * 0.07f
        stroke.pathEffect = null
        val blink = (t % 3.7f) < 0.12f
        for (side in intArrayOf(-1, 1)) {
            val x = side * ex
            when {
                mood == Mood.SLEEP || (blink && mood == Mood.WORK) -> {
                    path.reset()
                    path.moveTo(x - er * 1.2f, fy)
                    path.quadTo(x, fy + er * 1.5f, x + er * 1.2f, fy)
                    c.drawPath(path, stroke)
                }
                mood == Mood.JUMP -> {
                    path.reset()
                    path.moveTo(x - er * 1.2f, fy + er * 0.6f)
                    path.quadTo(x, fy - er * 1.6f, x + er * 1.2f, fy + er * 0.6f)
                    c.drawPath(path, stroke)
                }
                else -> {
                    circle(c, x, fy, er, INK)
                    circle(c, x - er * 0.3f, fy - er * 0.3f, er * 0.38f, Color.WHITE)
                }
            }
        }
        if (mood == Mood.ANGRY) {
            for (side in intArrayOf(-1, 1)) {
                path.reset()
                path.moveTo(side * r * 0.55f, fy - r * 0.30f)
                path.lineTo(side * r * 0.16f, fy - r * 0.16f)
                c.drawPath(path, stroke)
            }
        }
        // 볼터치
        val cheek = if (mood == Mood.ANGRY) Color.parseColor("#FF5A5A") else Color.parseColor("#FF9DB7")
        val ca = if (mood == Mood.ANGRY) 170 else 140
        circle(c, -r * 0.64f, fy + r * 0.28f, r * 0.15f, cheek, ca)
        circle(c, r * 0.64f, fy + r * 0.28f, r * 0.15f, cheek, ca)
        // 입
        val my = fy + r * 0.30f
        when (mood) {
            Mood.WORK -> {
                path.reset()
                path.moveTo(-r * 0.14f, my)
                path.quadTo(0f, my + r * 0.16f, r * 0.14f, my)
                c.drawPath(path, stroke)
            }
            Mood.JUMP -> {
                rect.set(-r * 0.13f, my - r * 0.02f, r * 0.13f, my + r * 0.2f)
                fill.color = Color.parseColor("#C94F6D")
                c.drawOval(rect, fill)
            }
            Mood.SLEEP -> {
                stroke.strokeWidth = r * 0.05f
                c.drawCircle(0f, my + r * 0.03f, r * 0.05f, stroke)
            }
            Mood.ANGRY -> {
                path.reset()
                path.moveTo(-r * 0.14f, my + r * 0.06f)
                path.quadTo(0f, my - r * 0.1f, r * 0.14f, my + r * 0.06f)
                c.drawPath(path, stroke)
            }
        }
    }

    private fun drawLaptop(c: Canvas, t: Float, r: Float, body: Int, out: Int) {
        // 노트북 뚜껑(뒷면)이 보이고, 손이 위에서 타자를 친다
        rect.set(-r * 0.62f, r * 0.62f, r * 0.62f, r * 1.12f)
        fill.color = Color.parseColor("#C7CFDD")
        c.drawRoundRect(rect, r * 0.1f, r * 0.1f, fill)
        stroke.color = Color.parseColor("#8D97AD")
        stroke.strokeWidth = r * 0.05f
        c.drawRoundRect(rect, r * 0.1f, r * 0.1f, stroke)
        circle(c, 0f, r * 0.87f, r * 0.07f, Color.parseColor("#FFFFFF"))
        for (side in intArrayOf(-1, 1)) {
            val bob = sin(t * 14f + side) * r * 0.05f
            circle(c, side * r * 0.5f, r * 0.58f + bob, r * 0.17f, out)
            circle(c, side * r * 0.5f, r * 0.58f + bob, r * 0.13f, body)
        }
    }

    private fun drawEffects(c: Canvas, mood: Mood, t: Float, p: Float, x: Float, y: Float, r: Float, s: Float) {
        when (mood) {
            Mood.SLEEP -> {
                text.color = Color.parseColor("#6D63A8")
                for (i in 0 until 3) {
                    val ph = ((t * 0.6f) + i / 3f) % 1f
                    text.alpha = ((1f - ph) * 255).toInt().coerceIn(0, 255)
                    text.textSize = s * (0.10f + 0.08f * ph)
                    c.drawText("Z", x + r * (0.9f + ph * 0.7f), y - r * (0.9f + ph * 1.2f), text)
                }
                text.alpha = 255
            }
            Mood.ANGRY -> {
                for (side in intArrayOf(-1, 1)) {
                    for (i in 0 until 2) {
                        val ph = ((t * 1.4f) + i * 0.5f) % 1f
                        circle(c, x + side * r * 0.8f, y - r * (1.2f + ph * 0.8f), r * 0.14f * (1f - ph), Color.WHITE, ((1f - ph) * 230).toInt())
                    }
                }
                text.color = Color.parseColor("#E5484D")
                text.textSize = s * 0.22f
                c.drawText("!", x + r * 0.95f, y - r * 1.05f, text)
            }
            Mood.JUMP -> {
                for (i in 0 until 4) {
                    val a = i * (PI.toFloat() / 2f) + PI.toFloat() / 4f
                    val d = r * (1.5f + p * 0.5f)
                    circle(c, x + cos(a) * d, y + sin(a) * d * 0.9f, r * 0.08f * (1f - p * 0.5f), Color.parseColor("#FFC93C"), ((1f - p) * 255).toInt())
                }
            }
            Mood.WORK -> Unit
        }
    }
}
