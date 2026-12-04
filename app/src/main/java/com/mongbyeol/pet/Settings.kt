package com.mongbyeol.pet

import android.content.Context
import java.util.Calendar

/** 앱 설정 저장소 (SharedPreferences) */
class Settings(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("pet", Context.MODE_PRIVATE)

    var showCloud: Boolean
        get() = p.getBoolean("showCloud", true)
        set(v) { p.edit().putBoolean("showCloud", v).apply() }

    var showStar: Boolean
        get() = p.getBoolean("showStar", true)
        set(v) { p.edit().putBoolean("showStar", v).apply() }

    /** 내가 올린 사진으로 만든 캐릭터 표시 */
    var showCustom: Boolean
        get() = p.getBoolean("showCustom", false)
        set(v) { p.edit().putBoolean("showCustom", v).apply() }

    /** 사진 배경 자동 제거 */
    var customRemoveBg: Boolean
        get() = p.getBoolean("customRemoveBg", true)
        set(v) { p.edit().putBoolean("customRemoveBg", v).apply() }

    /** 배경 제거 강도 1~100 */
    var customStrength: Int
        get() = p.getInt("customStrength", 35)
        set(v) { p.edit().putInt("customStrength", v).apply() }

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

    fun posX(pet: Pet): Int = p.getInt("x_${pet.name}", -1)
    fun posY(pet: Pet): Int = p.getInt("y_${pet.name}", -1)
    fun savePos(pet: Pet, x: Int, y: Int) {
        p.edit().putInt("x_${pet.name}", x).putInt("y_${pet.name}", y).apply()
    }
    fun resetPos() {
        val e = p.edit()
        for (pet in Pet.values()) { e.remove("x_${pet.name}"); e.remove("y_${pet.name}") }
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
