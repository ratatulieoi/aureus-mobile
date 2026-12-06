package com.capacitorjs.plugins.localnotifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aureus.moneytracking.platform.ReminderBroadcast
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup

class LocalNotificationRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED,
                "android.intent.action.QUICKBOOT_POWERON")) return
        ReminderBroadcast.run(this, context) { LegacyNotificationCleanup.restoreLocked(it) }
    }
}
