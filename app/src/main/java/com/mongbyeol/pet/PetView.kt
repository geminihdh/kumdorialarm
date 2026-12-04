package com.mongbyeol.pet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/** 캐릭터 한 마리 + 말풍선을 그리는 뷰. 드래그로 이동, 탭하면 점프, 연타하면 화남 */
class PetView(
    ctx: Context,
    val ch: Chara,
    private var sizePx: Int,
    private val draggable: Boolean,
) : View(ctx) {

    var asleep = false
    var amp = 1f
    var captionsOn = true
    var touchable = true
    var onDrag: ((Int, Int) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null
    var onTouched: (() -> Unit)? = null

    private val t0 = SystemClock.uptimeMillis()
    private var jumpAt = -10_000L
    private var angryAt = -10_000L
    private var caption: StaticLayout? = null
    private var captionUntil = 0L
    private val taps = ArrayDeque<Long>()

    private val bubbleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bubbleLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#CDBFFF")
        strokeWidth = 3f
    }
    private val tail = Path()
    private val box = RectF()

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    fun contentW() = (sizePx * 1.5f).toInt()
    fun bubbleH() = (sizePx * 0.78f).toInt()
    fun contentH() = sizePx + bubbleH()

    fun setPetSize(px: Int) {
        sizePx = px
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(contentW(), contentH())
    }

    private val frame = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 33)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(frame)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    /** 말풍선 띄우기 */
    fun say(msg: String, ms: Long = 3500) {
        if (!captionsOn) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3B3355")
            textSize = sizePx * 0.13f
            typeface = Typeface.DEFAULT_BOLD
        }
        val maxW = (contentW() - sizePx * 0.3f).toInt()
        caption = StaticLayout.Builder.obtain(msg, 0, msg.length, tp, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(3)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        captionUntil = SystemClock.uptimeMillis() + ms
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val t = (now - t0) / 1000f
        var mood = if (asleep) Mood.SLEEP else Mood.WORK
        var p = 0f
        if (now - angryAt < 2500) {
            mood = Mood.ANGRY
            p = (now - angryAt) / 2500f
        } else if (now - jumpAt < 900) {
            mood = Mood.JUMP
            p = (now - jumpAt) / 900f
        }
        Painter.draw(canvas, ch.kind, CustomChar.sprite(ch.id), mood, t, p, width / 2f, bubbleH() + sizePx * 0.5f, sizePx.toFloat(), amp)

        val cap = caption
        if (cap != null && captionsOn && now < captionUntil) {
            val left = captionUntil - now
            val a = if (left < 400) (left * 255 / 400).toInt() else 255
            drawBubble(canvas, cap, a)
        }
    }

    private fun drawBubble(c: Canvas, cap: StaticLayout, alpha: Int) {
        val padX = sizePx * 0.10f
        val padY = sizePx * 0.07f
        val tailH = sizePx * 0.09f
        val w = cap.width + padX * 2
        val h = cap.height + padY * 2
        val bottom = (bubbleH() - tailH).coerceAtLeast(h)
        val top = bottom - h
        val left = (width - w) / 2f
        bubbleLine.color = (if (ch.kind == "custom") CustomChar.sprite(ch.id)?.tint else null) ?: Color.parseColor("#CDBFFF")
        bubbleFill.alpha = alpha
        bubbleLine.alpha = alpha
        box.set(left, top, left + w, bottom)
        c.drawRoundRect(box, sizePx * 0.12f, sizePx * 0.12f, bubbleFill)
        c.drawRoundRect(box, sizePx * 0.12f, sizePx * 0.12f, bubbleLine)
        tail.reset()
        tail.moveTo(width / 2f - tailH, bottom - 1)
        tail.lineTo(width / 2f, bottom + tailH)
        tail.lineTo(width / 2f + tailH, bottom - 1)
        tail.close()
        c.drawPath(tail, bubbleFill)
        c.save()
        c.translate(left + padX, top + padY)
        cap.paint.alpha = alpha
        cap.draw(c)
        c.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!touchable) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                lastX = e.rawX; lastY = e.rawY
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggable) {
                    if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > slop) dragging = true
                    if (dragging) {
                        val ix = (e.rawX - lastX).toInt()
                        val iy = (e.rawY - lastY).toInt()
                        lastX += ix
                        lastY += iy
                        if (ix != 0 || iy != 0) onDrag?.invoke(ix, iy)
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) onDragEnd?.invoke() else tap()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private fun tap() {
        val now = SystemClock.uptimeMillis()
        taps.addLast(now)
        while (taps.isNotEmpty() && now - taps.first() > 2500) taps.removeFirst()
        if (taps.size >= 5) {
            angryAt = now
            taps.clear()
            say(Lines.angry.random(), 2500)
        } else {
            jumpAt = now
            say(if (asleep) Lines.wake.random() else Lines.tap.random())
        }
        onTouched?.invoke()
    }
}

/** 말풍선 문구 */
object Lines {
    val work = listOf(
        "열심히 일하는 중이에요 ⌨️",
        "조금만 더 하면 끝이에요!",
        "커피 한 잔 어때요? ☕",
        "스트레칭 한번 할까요?",
        "물 마시는 거 잊지 마세요 💧",
        "집중, 집중…!",
    )
    val tap = listOf(
        "왜 불렀어요? 😊",
        "폴짝! 신나요!",
        "오늘도 수고했어요!",
        "간지러워요~",
        "같이 힘내요! 💪",
    )
    val wake = listOf(
        "으음… 깜짝이야!",
        "zZ… 어, 불렀어요?",
        "조금만 더 잘래요…",
    )
    val angry = listOf(
        "자꾸 누르면 화낼 거예요!",
        "그만 눌러요! 😠",
        "이제 정말 화났어요!",
    )
    val goWork = listOf("출근했어요! 오늘도 힘내요 🌞", "일할 시간이에요!")
    val goSleep = listOf("퇴근 시간이에요, 수고했어요 🌙", "이제 쉬어도 돼요. 잘 자요~")
    val napping = listOf("꾸벅꾸벅… 잠깐 졸아요 😴")
}
