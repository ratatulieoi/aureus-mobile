package com.aureus.moneytracking.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup

class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        ReminderBroadcast.run(this, context) { LegacyNotificationCleanup.restoreLocked(it) }
    }

    private companion object {
        val ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_USER_UNLOCKED)
    }
}
