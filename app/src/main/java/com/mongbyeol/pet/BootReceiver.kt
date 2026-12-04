package com.mongbyeol.pet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 폰을 켤 때 자동 시작 (설정에서 켠 경우만) */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Settings(context).startup) return
        if (!android.provider.Settings.canDrawOverlays(context)) return
        try { PetService.start(context) } catch (_: Exception) {}
    }
}
