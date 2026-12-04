package com.mongbyeol.pet

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Toast
import android.widget.Switch
import android.widget.TextView

/** 설정 화면. 화면 구성은 코드로 직접 만든다 */
class SettingsActivity : Activity() {

    private lateinit var s: Settings
    private lateinit var statusText: TextView
    private lateinit var runBtn: Button
    private lateinit var permBtn: Button
    private lateinit var root: LinearLayout

    private val bg = Color.parseColor("#F6F1FF")
    private val primary = Color.parseColor("#7C5CFF")
    private val ink = Color.parseColor("#3B3355")
    private val sub = Color.parseColor("#8A82A8")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s = Settings(this)
        CustomChar.load(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)
        build()
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    // ---------- 화면 만들기 ----------

    private fun build() {
        root.addView(TextView(this).apply {
            text = "몽실별 펫"
            textSize = 26f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "화면 위에서 함께 일하고, 졸고, 놀아주는 작은 친구들"
            textSize = 13f
            setTextColor(sub)
            setPadding(0, dp(2), 0, dp(14))
        })

        // 미리보기
        val preview = card()
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        val shown = Pet.values().filter { it != Pet.CUSTOM || CustomChar.has(this) }
        val pv = if (shown.size >= 3) dp(62) else dp(90)
        for (pet in shown) {
            val v = PetView(this, pet, pv, false)
            v.captionsOn = true
            row.addView(v)
        }
        preview.addView(row)
        preview.addView(label("캐릭터를 눌러 보세요. 5번 연속으로 누르면 화내요!", 12f, sub, center = true))
        root.addView(preview)

        // 실행
        val run = card()
        statusText = label("", 14f, ink)
        run.addView(statusText)
        permBtn = button("① 다른 앱 위에 표시 허용하기") {
            startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
            )
        }
        run.addView(permBtn)
        runBtn = button("② 시작하기") {
            if (PetService.running) PetService.stop(this) else {
                if (!android.provider.Settings.canDrawOverlays(this)) return@button
                PetService.start(this)
            }
            it.postDelayed({ refreshStatus() }, 400)
        }
        run.addView(runBtn)
        root.addView(run)

        // 캐릭터
        val chars = card()
        chars.addView(title("캐릭터 고르기"))
        chars.addView(label("눌러서 함께할 친구를 고르세요. 여러 명도 좋아요.", 12f, sub))
        chars.addView(tileRow())
        chars.addView(seekRow("크기", 60, 160, s.sizeDp, { "${it}dp" }) { s.sizeDp = it; applyChange() })
        chars.addView(seekRow("투명도", 30, 100, s.opacity, { "${it}%" }) { s.opacity = it; applyChange() })
        chars.addView(segmented("움직임", listOf("차분", "보통", "활발"), s.motion) { s.motion = it; applyChange() })
        chars.addView(button("위치 처음으로 되돌리기") { s.resetPos(); applyChange() }.also { styleSecondary(it) })
        root.addView(chars)

        // 내 캐릭터 만들기
        val mine = card()
        mine.addView(title("내 캐릭터 만들기"))
        mine.addView(label("내 사진이나 그림을 고르면 배경을 지우고 캐릭터로 만들어 줘요. 사진은 폰 안에서만 처리돼요.", 12f, sub))
        mine.addView(button(if (CustomChar.has(this)) "다른 사진으로 바꾸기" else "사진 고르기") { pickImage() })
        if (CustomChar.hasOriginal(this)) {
            mine.addView(switchRow("배경 자동 제거", s.customRemoveBg) { s.customRemoveBg = it; rebuildCustom() })
            if (s.customRemoveBg) {
                mine.addView(seekRow("제거 강도", 1, 100, s.customStrength, { "$it" }) { s.customStrength = it; rebuildCustom() })
                mine.addView(label("배경이 남으면 강도를 올리고, 캐릭터가 깎이면 내려 보세요.", 12f, sub))
            }
            mine.addView(button("내 캐릭터 지우기") {
                CustomChar.clear(this)
                s.showCustom = false
                applyChange()
                recreate()
            }.also { styleSecondary(it) })
        }
        status = label("", 12f, primary)
        mine.addView(status)
        root.addView(mine)

        // 근무 시간
        val work = card()
        work.addView(title("일하는 시간"))
        work.addView(label("이 시간 밖에는 쿨쿨 자요.", 12f, sub))
        work.addView(timeRow("출근", s.workStart) { s.workStart = it; applyChange() })
        work.addView(timeRow("퇴근", s.workEnd) { s.workEnd = it; applyChange() })
        work.addView(switchRow("주말에는 쉬기", s.weekendRest) { s.weekendRest = it; applyChange() })
        work.addView(seekRow("졸기까지 (0=끄기)", 0, 60, s.idleMin, { if (it == 0) "끔" else "${it}분" }) { s.idleMin = it; applyChange() })
        work.addView(label("화면을 켜거나 캐릭터를 만진 뒤 이 시간이 지나면 졸아요.", 12f, sub))
        root.addView(work)

        // 기타
        val etc = card()
        etc.addView(title("기타"))
        etc.addView(switchRow("말풍선 보이기", s.captions) { s.captions = it; applyChange() })
        etc.addView(switchRow("폰을 켤 때 자동 시작", s.startup) { s.startup = it })
        root.addView(etc)

        root.addView(label("알림창의 [숨기기] [종료] 버튼으로 언제든 끌 수 있어요.", 12f, sub, center = true).apply {
            setPadding(0, dp(8), 0, 0)
        })
    }

    private fun applyChange() = PetService.reload(this)

    private var status: TextView? = null
    private val REQ_PICK = 42

    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(i, "캐릭터로 만들 사진 고르기"), REQ_PICK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        status?.text = "사진을 분석하는 중…"
        Thread {
            val ok = CustomChar.importUri(this, uri) &&
                CustomChar.process(this, s.customRemoveBg, s.customStrength)
            runOnUiThread {
                if (ok) {
                    s.showCustom = true
                    applyChange()
                    Toast.makeText(this, "내 캐릭터가 만들어졌어요!", Toast.LENGTH_SHORT).show()
                    recreate()
                } else {
                    status?.text = "사진을 읽지 못했어요. 다른 사진으로 해 보세요."
                }
            }
        }.start()
    }

    /** 배경 제거 설정이 바뀌면 원본으로 다시 만든다 */
    private fun rebuildCustom() {
        status?.text = "다시 만드는 중…"
        Thread {
            val ok = CustomChar.process(this, s.customRemoveBg, s.customStrength)
            runOnUiThread {
                if (ok) { applyChange(); recreate() } else status?.text = "다시 만들지 못했어요."
            }
        }.start()
    }

    /** 캐릭터 고르기 카드: 미리보기가 있는 선택 칸 3개 */
    private fun tileRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        for (pet in Pet.values()) {
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            val hasImg = pet != Pet.CUSTOM || CustomChar.has(this)
            fun selected(): Boolean = when (pet) {
                Pet.CLOUD -> s.showCloud
                Pet.STAR -> s.showStar
                Pet.CUSTOM -> s.showCustom && hasImg
            }
            fun paint() {
                val sel = selected()
                tile.background = GradientDrawable().apply {
                    setColor(if (sel) Color.parseColor("#EEE8FF") else Color.parseColor("#F7F5FB"))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(2), if (sel) primary else Color.TRANSPARENT)
                }
            }
            if (hasImg) {
                val v = PetView(this, pet, dp(58), false)
                v.captionsOn = false
                v.touchable = false   // 칸 전체가 클릭을 받도록 미리보기는 터치를 받지 않는다
                tile.addView(v)
            } else {
                tile.addView(TextView(this).apply {
                    text = "＋"
                    textSize = 30f
                    gravity = Gravity.CENTER
                    setTextColor(primary)
                }, LinearLayout.LayoutParams(dp(58) * 3 / 2, dp(58) + dp(45)))
            }
            tile.addView(TextView(this).apply {
                text = if (hasImg) pet.label else "사진 추가"
                textSize = 13f
                setTextColor(ink)
                gravity = Gravity.CENTER
            })
            paint()
            tile.setOnClickListener {
                if (!hasImg) { pickImage(); return@setOnClickListener }
                val count = (if (s.showCloud) 1 else 0) + (if (s.showStar) 1 else 0) + (if (s.showCustom && CustomChar.has(this)) 1 else 0)
                if (selected() && count <= 1) {
                    Toast.makeText(this, "한 명은 꼭 있어야 해요", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                when (pet) {
                    Pet.CLOUD -> s.showCloud = !s.showCloud
                    Pet.STAR -> s.showStar = !s.showStar
                    Pet.CUSTOM -> s.showCustom = !s.showCustom
                }
                paint()
                applyChange()
            }
            row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (pet != Pet.CLOUD) leftMargin = dp(6)
            })
        }
        return row
    }

    private fun refreshStatus() {
        val ok = android.provider.Settings.canDrawOverlays(this)
        val on = PetService.running
        statusText.text = when {
            !ok -> "아직 '다른 앱 위에 표시' 권한이 없어요."
            on -> "지금 화면에서 놀고 있어요 🎈"
            else -> "준비됐어요. 시작해 볼까요?"
        }
        permBtn.visibility = if (ok) View.GONE else View.VISIBLE
        runBtn.text = if (on) "끝내기" else "② 시작하기"
        runBtn.isEnabled = ok
        runBtn.alpha = if (ok) 1f else 0.5f
    }

    // ---------- 작은 부품들 ----------

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 20)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        }
        elevation = dp(2).toFloat()
    }

    private fun title(t: String) = TextView(this).apply {
        text = t
        textSize = 16f
        setTextColor(ink)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, 0, 0, dp(6))
    }

    private fun label(t: String, size: Float, color: Int, center: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (center) gravity = Gravity.CENTER
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun button(t: String, onClick: (View) -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = 15f
        background = rounded(primary, 14)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(8) }
        setOnClickListener { onClick(it) }
    }

    private fun styleSecondary(b: Button) {
        b.setTextColor(primary)
        b.background = rounded(Color.parseColor("#EEE8FF"), 14)
    }

    private fun switchRow(t: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        r.addView(TextView(this).apply { text = t; textSize = 15f; setTextColor(ink) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, v -> onChange(v) }
        })
        return r
    }

    private fun seekRow(t: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, onChange: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(6), 0, dp(2)) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val valueText = TextView(this).apply { text = fmt(value); textSize = 14f; setTextColor(primary); typeface = Typeface.DEFAULT_BOLD }
        head.addView(TextView(this).apply { text = t; textSize = 15f; setTextColor(ink) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(valueText)
        box.addView(head)
        box.addView(SeekBar(this).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { valueText.text = fmt(p + min) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { onChange((sb?.progress ?: 0) + min) }
            })
        })
        return box
    }

    private fun segmented(t: String, names: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(4)) }
        box.addView(TextView(this).apply { text = t; textSize = 15f; setTextColor(ink) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        val btns = ArrayList<TextView>()
        fun paint(sel: Int) {
            btns.forEachIndexed { i, b ->
                b.background = rounded(if (i == sel) primary else Color.parseColor("#EEE8FF"), 12)
                b.setTextColor(if (i == sel) Color.WHITE else primary)
            }
        }
        names.forEachIndexed { i, n ->
            val b = TextView(this).apply {
                text = n
                gravity = Gravity.CENTER
                textSize = 14f
                setOnClickListener { paint(i); onPick(i) }
            }
            btns.add(b)
            row.addView(b, LinearLayout.LayoutParams(0, dp(40), 1f).apply { if (i > 0) leftMargin = dp(6) })
        }
        paint(selected)
        box.addView(row)
        return box
    }

    private fun timeRow(t: String, value: String, onPick: (String) -> Unit): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        r.addView(TextView(this).apply { text = t; textSize = 15f; setTextColor(ink) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val v = TextView(this).apply {
            text = value
            textSize = 16f
            setTextColor(primary)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.parseColor("#EEE8FF"), 12)
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        v.setOnClickListener {
            val m = Settings.parseClock(v.text.toString())
            TimePickerDialog(this, { _, h, mi ->
                val str = "%02d:%02d".format(h, mi)
                v.text = str
                onPick(str)
            }, m / 60, m % 60, true).show()
        }
        r.addView(v)
        return r
    }
}
