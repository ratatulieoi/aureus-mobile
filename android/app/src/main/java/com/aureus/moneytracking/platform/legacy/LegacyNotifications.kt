package com.aureus.moneytracking.platform.legacy

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aureus.moneytracking.R
import com.aureus.moneytracking.platform.ReminderCoordinator
import java.io.IOException
import org.json.JSONObject

internal object LegacyNotifications {
    fun build(context: Context, id: Int, source: JSONObject): Notification {
        val channel = source.optString("channelId").ifBlank { ReminderCoordinator.CHANNEL }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(source.optString("title"))
            .setContentText(source.optString("body"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(source.optString("body")))
            .setAutoCancel(source.optBoolean("autoCancel", true))
            .setOngoing(source.optBoolean("ongoing", false))
            .setContentIntent(ReminderCoordinator.launchIntent(context, id))
        val actionType = source.optString("actionTypeId")
        if (actionType.isNotEmpty()) {
            val actions = context.getSharedPreferences("ACTION_TYPE_STORE$actionType", Context.MODE_PRIVATE)
            if (actions.getInt("count", 0) > 0) {
                throw IOException("Aksi pengingat lama memerlukan pembukaan Aureus untuk migrasi.")
            }
        }
        val dismiss = Intent().setClassName(context.packageName, "com.capacitorjs.plugins.localnotifications.NotificationDismissReceiver")
            .putExtra("LocalNotificationId", id)
            .putExtra("LocalNotificationUserAction", "dismiss")
        builder.setDeleteIntent(PendingIntent.getBroadcast(context, id, dismiss,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
        return builder.build()
    }
}
