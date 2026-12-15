package com.aureus.moneytracking.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aureus.moneytracking.MainActivity
import com.aureus.moneytracking.R
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WORK_NAME = "aureus-release-check"
private const val CHANNEL = "aureus-updates"
private const val NOTICE_ID = 42
internal const val OPEN_UPDATE = "$PACKAGE_NAME.OPEN_UPDATE"

class UpdateCheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main.immediate) {
        val checked = AndroidUpdater.get(applicationContext).periodicCheck()
        if (!checked && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

internal fun scheduleChecks(context: Context, automatic: Boolean) {
    val work = WorkManager.getInstance(context)
    if (!automatic) {
        work.cancelUniqueWork(WORK_NAME)
        return
    }
    val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
        .setInitialDelay(12, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
}

internal class UpdateNotices(private val context: Context, private val prefs: SharedPreferences) {
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Pembaruan Aureus", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }

    fun enabled(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        if (!manager.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 || manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun clear() {
        manager.cancel(CHANNEL, NOTICE_ID)
    }

    fun seen(release: UpdateRelease) {
        prefs.edit().putInt("notified", release.versionCode).remove("pending").apply()
        clear()
    }

    fun isPending(intent: Intent, release: UpdateRelease): Boolean =
        intent.action == OPEN_UPDATE && prefs.getInt("pending", 0) == release.versionCode

    fun post(release: UpdateRelease) {
        if (prefs.getInt("notified", 0) >= release.versionCode || !enabled()) return
        val open = Intent(context, MainActivity::class.java).apply {
            action = OPEN_UPDATE
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val tap = PendingIntent.getActivity(context, NOTICE_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Pembaruan Aureus tersedia")
            .setContentText("Lihat versi ${release.versionName} sebelum mengunduh.")
            .setContentIntent(tap)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(CHANNEL, NOTICE_ID, notice)
            prefs.edit().putInt("notified", release.versionCode).putInt("pending", release.versionCode).apply()
        } catch (_: SecurityException) {
            // The user can revoke notification access between the check and the post.
        }
    }
}
