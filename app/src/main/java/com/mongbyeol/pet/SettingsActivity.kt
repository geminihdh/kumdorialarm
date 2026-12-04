package com.mongbyeol.pet

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** 설정 화면. 화면 구성은 코드로 직접 만든다 */
class SettingsActivity : Activity() {

    private lateinit var s: Settings
    private lateinit var statusText: TextView
    private lateinit var runBtn: Button
    private lateinit var permBtn: Button
    private lateinit var root: LinearLayout
    private var msg: TextView? = null

    /** 사진 고르기의 대상: null이면 새 캐릭터, 아니면 그 캐릭터의 그림을 바꾼다 */
    private var pickTarget: String? = null
    private val REQ_PICK = 42

    private val primary = Color.parseColor("#7C5CFF")
    private val ink = Color.parseColor("#3B3355")
    private val sub = Color.parseColor("#8A82A8")
    private val soft = Color.parseColor("#EEE8FF")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s = Settings(this)
        CustomChar.loadAll(this, s.chars)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#F6F1FF")); isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)
        build()
        if (s.cloudUrl.isNotBlank()) {
            val app = applicationContext
            Thread {
                val changed = try { Cloud.sync(app) } catch (e: Exception) { false }
                if (changed) runOnUiThread { PetService.reload(this); recreate() }
            }.start()
        }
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
            text = "꿈돌이 퇴근 알리미"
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

        // 미리보기: 보이도록 켠 캐릭터 (최대 3명)
        val chars = s.chars
        val shown = chars.filter { it.show && (it.kind != "custom" || CustomChar.sprite(it.id) != null) }.take(3)
        val preview = card()
        if (shown.isEmpty()) {
            preview.addView(label("보이는 캐릭터가 없어요. 아래에서 켜거나 새로 만들어 보세요.", 13f, sub, center = true))
        } else {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
            val pv = if (shown.size >= 3) dp(62) else dp(90)
            for (ch in shown) {
                val v = PetView(this, ch, pv, false)
                v.captionsOn = true
                row.addView(v)
            }
            preview.addView(row)
            preview.addView(label("캐릭터를 눌러 보세요. 5번 연속으로 누르면 화내요!", 12f, sub, center = true))
        }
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

        // 내 캐릭터들 (여러 명 추가 / 켜기·끄기 / 이름 바꾸기 / 그림 바꾸기 / 삭제)
        val lib = card()
        lib.addView(title("캐릭터 관리"))
        lib.addView(label("캐릭터는 몇 명이든 추가할 수 있고, 기본 캐릭터도 바꾸거나 지울 수 있어요.", 12f, sub))
        for (ch in chars) lib.addView(charRow(ch))
        lib.addView(button("＋ 새 캐릭터 만들기 (사진 고르기)") { pickFor(null) })
        val missing = defaultChars().filter { d -> chars.none { it.id == d.id } }
        if (missing.isNotEmpty()) {
            lib.addView(button("기본 캐릭터 되돌리기 (${missing.joinToString { it.name }})") {
                mutate { l -> l.addAll(0, missing) }
                missing.forEach { pushAsync(it, false, false) }
                applyChange()
                recreate()
            }.also { styleSecondary(it) })
        }
        msg = label("", 12f, primary)
        lib.addView(msg)
        root.addView(lib)

        // 구글시트 공유
        val cloud = card()
        cloud.addView(title("구글시트로 캐릭터 공유"))
        cloud.addView(label("연결하면 누가 들어와도 같은 캐릭터가 보이고, 누구나 추가·이름 바꾸기·사진 바꾸기·삭제를 할 수 있어요. 설정 방법은 저장소의 google/SETUP.md에 있어요.", 12f, sub))
        val urlInput = EditText(this).apply {
            setText(s.cloudUrl)
            hint = "https://script.google.com/macros/s/…/exec"
            textSize = 13f
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        cloud.addView(urlInput)
        val connected = s.cloudUrl.isNotBlank()
        val cloudMsg = label(if (connected) "연결됨 · 1분마다 자동으로 맞춰요" else "연결 안 됨 · 지금은 이 폰에만 저장돼요", 12f, primary)
        if (!connected) {
            cloud.addView(button("연결하기") {
                val u = urlInput.text.toString().trim()
                if (!Regex("^https://script\\.google\\.com/.+/exec$").matches(u)) {
                    cloudMsg.text = "주소가 올바르지 않아요. https://script.google.com/macros/s/…/exec 모양이어야 해요."
                    return@button
                }
                cloudMsg.text = "연결하는 중…"
                val app = applicationContext
                Thread {
                    val ok = Cloud.reachable(u)
                    if (ok) { s.cloudUrl = u; Cloud.sync(app) }
                    runOnUiThread {
                        if (ok) { applyChange(); recreate() }
                        else cloudMsg.text = "연결하지 못했어요. 주소와 배포 설정(액세스: 모든 사용자)을 확인해 주세요."
                    }
                }.start()
            })
        } else {
            cloud.addView(button("지금 동기화") {
                cloudMsg.text = "동기화하는 중…"
                val app = applicationContext
                Thread {
                    val ok = Cloud.reachable(s.cloudUrl)
                    val changed = ok && Cloud.sync(app)
                    runOnUiThread {
                        if (!ok) cloudMsg.text = "서버에 연결하지 못했어요."
                        else { if (changed) applyChange(); recreate() }
                    }
                }.start()
            }.also { styleSecondary(it) })
            cloud.addView(button("연결 끊기") {
                s.cloudUrl = ""
                recreate()
            }.also { styleSecondary(it) })
        }
        cloud.addView(cloudMsg)
        root.addView(cloud)

        // 꾸미기
        val look = card()
        look.addView(title("꾸미기"))
        look.addView(seekRow("크기", 60, 160, s.sizeDp, { "${it}dp" }) { s.sizeDp = it; applyChange() })
        look.addView(seekRow("투명도", 30, 100, s.opacity, { "${it}%" }) { s.opacity = it; applyChange() })
        look.addView(segmented("움직임", listOf("차분", "보통", "활발"), s.motion) { s.motion = it; applyChange() })
        look.addView(button("위치 처음으로 되돌리기") { s.resetPos(); applyChange() }.also { styleSecondary(it) })
        root.addView(look)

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

    // ---------- 캐릭터 관리 ----------

    private fun applyChange() = PetService.reload(this)

    /** 공유 서버로 올리기 (연결 안 했으면 아무 일도 안 한다) */
    private fun pushAsync(ch: Chara, withImg: Boolean, withOrig: Boolean) {
        val app = applicationContext
        val copy = ch.copy()
        Thread { try { Cloud.pushChar(app, copy, withImg, withOrig) } catch (_: Exception) {} }.start()
    }

    private fun mutate(block: (MutableList<Chara>) -> Unit) {
        val l = s.chars.toMutableList()
        block(l)
        s.chars = l
    }

    private fun charRow(ch: Chara): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#F7F5FB"), 16)
            setPadding(dp(10), dp(8), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ready = ch.kind != "custom" || CustomChar.sprite(ch.id) != null
        if (ready) {
            val v = PetView(this, ch, dp(50), false)
            v.captionsOn = false
            top.addView(v)
        } else {
            top.addView(TextView(this).apply { text = "?"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(sub) },
                LinearLayout.LayoutParams(dp(75), dp(89)))
        }
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), 0) }
        names.addView(TextView(this).apply {
            text = "${ch.name}  ✎"
            textSize = 16f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { rename(ch) }
        })
        names.addView(TextView(this).apply {
            text = if (ch.kind == "custom") "내 사진 캐릭터" else "기본 캐릭터"
            textSize = 12f
            setTextColor(sub)
        })
        top.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(Switch(this).apply {
            isChecked = ch.show
            setOnCheckedChangeListener { _, v -> mutate { l -> l.firstOrNull { it.id == ch.id }?.show = v }; applyChange() }
        })
        box.addView(top)

        if (ch.kind == "custom") {
            box.addView(switchRow("배경 자동 제거", ch.removeBg) { v ->
                mutate { l -> l.firstOrNull { it.id == ch.id }?.removeBg = v }
                rebuild(ch.id)
            })
            if (ch.removeBg) {
                box.addView(seekRow("제거 강도", 1, 100, ch.strength, { "$it" }) { v ->
                    mutate { l -> l.firstOrNull { it.id == ch.id }?.strength = v }
                    rebuild(ch.id)
                })
            }
        }

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        btns.addView(smallBtn(if (ch.kind == "custom") "사진 바꾸기" else "사진으로 바꾸기") { pickFor(ch.id) },
            LinearLayout.LayoutParams(0, dp(40), 1f))
        btns.addView(smallBtn("삭제") { confirmDelete(ch) },
            LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(8) })
        box.addView(btns)
        return box
    }

    private fun rename(ch: Chara) {
        val input = EditText(this).apply {
            setText(ch.name)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle("이름 바꾸기")
            .setView(input)
            .setPositiveButton("확인") { _, _ ->
                val n = input.text.toString().trim().take(12)
                if (n.isNotEmpty()) {
                    mutate { l -> l.firstOrNull { it.id == ch.id }?.name = n }
                    s.chars.firstOrNull { it.id == ch.id }?.let { pushAsync(it, false, false) }
                    recreate()
                }
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun confirmDelete(ch: Chara) {
        AlertDialog.Builder(this)
            .setTitle("${ch.name}을(를) 지울까요?")
            .setMessage(if (ch.kind == "custom") "올려 둔 사진도 함께 지워져요." else "나중에 '기본 캐릭터 되돌리기'로 다시 만날 수 있어요.")
            .setPositiveButton("지우기") { _, _ ->
                mutate { l -> l.removeAll { it.id == ch.id } }
                CustomChar.delete(this, ch.id)
                val app = applicationContext
                Thread { Cloud.pushRemove(app, ch.id) }.start()
                applyChange()
                recreate()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun pickFor(target: String?) {
        pickTarget = target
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
        val target = pickTarget
        val id = target ?: ("c" + System.currentTimeMillis())
        val existing = s.chars.firstOrNull { it.id == id }
        val removeBg = existing?.removeBg ?: true
        val strength = existing?.strength ?: 35
        msg?.text = "사진을 분석하는 중…"
        Thread {
            val ok = CustomChar.importUri(this, id, uri) && CustomChar.process(this, id, removeBg, strength)
            runOnUiThread {
                if (ok) {
                    mutate { l ->
                        val e = l.firstOrNull { it.id == id }
                        if (e != null) {
                            e.kind = "custom"
                            e.show = true
                        } else {
                            val n = l.count { it.kind == "custom" } + 1
                            l.add(Chara(id, "custom", "내 캐릭터 $n"))
                        }
                    }
                    s.chars.firstOrNull { it.id == id }?.let { pushAsync(it, true, true) }
                    applyChange()
                    Toast.makeText(this, "캐릭터가 만들어졌어요!", Toast.LENGTH_SHORT).show()
                    recreate()
                } else {
                    msg?.text = "사진을 읽지 못했어요. 다른 사진으로 해 보세요."
                }
            }
        }.start()
    }

    /** 배경 제거 설정이 바뀌면 저장된 원본으로 그 캐릭터만 다시 만든다 */
    private fun rebuild(id: String) {
        val ch = s.chars.firstOrNull { it.id == id } ?: return
        msg?.text = "다시 만드는 중…"
        Thread {
            Cloud.fetchOrigIfMissing(applicationContext, id)
            val ok = CustomChar.process(this, id, ch.removeBg, ch.strength)
            runOnUiThread {
                if (ok) {
                    pushAsync(ch, true, false)
                    applyChange()
                    recreate()
                } else msg?.text = "다시 만들지 못했어요."
            }
        }.start()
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
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(10) }
        setOnClickListener { onClick(it) }
    }

    private fun smallBtn(t: String, onClick: () -> Unit) = TextView(this).apply {
        text = t
        gravity = Gravity.CENTER
        textSize = 14f
        setTextColor(primary)
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(soft, 12)
        setOnClickListener { onClick() }
    }

    private fun styleSecondary(b: Button) {
        b.setTextColor(primary)
        b.background = rounded(soft, 14)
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
                b.background = rounded(if (i == sel) primary else soft, 12)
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
            background = rounded(soft, 12)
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
