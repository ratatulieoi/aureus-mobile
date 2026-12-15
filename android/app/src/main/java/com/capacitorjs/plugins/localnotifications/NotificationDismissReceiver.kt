package com.capacitorjs.plugins.localnotifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aureus.moneytracking.platform.ReminderBroadcast
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup

class NotificationDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderBroadcast.run(this, context) { LegacyNotificationCleanup.dismissLocked(it, intent) }
    }
}
