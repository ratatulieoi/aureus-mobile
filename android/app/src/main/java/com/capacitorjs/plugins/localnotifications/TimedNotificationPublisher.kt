package com.capacitorjs.plugins.localnotifications

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aureus.moneytracking.platform.ReminderBroadcast
import com.aureus.moneytracking.platform.ReminderCoordinator
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup

/** Keeps the component identity of alarms registered by the previously installed APK. */
class TimedNotificationPublisher : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.setExtrasClassLoader(Notification::class.java.classLoader)
        if (intent.hasExtra("LocalNotificationId")) {
            // Retain delivery evidence even if this receiver times out waiting for the coordinator.
            ReminderCoordinator.legacyBroadcastIds.add(intent.getIntExtra("LocalNotificationId", Int.MIN_VALUE))
        }
        ReminderBroadcast.run(this, context) { LegacyNotificationCleanup.receiveLocked(it, intent) }
    }
}
