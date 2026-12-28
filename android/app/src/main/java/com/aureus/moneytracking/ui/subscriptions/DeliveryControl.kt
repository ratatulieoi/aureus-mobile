package com.aureus.moneytracking.ui.subscriptions

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.aureus.moneytracking.ui.design.PreferenceSwitch
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aureus.moneytracking.platform.AndroidReminderScheduler
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.AureusViewModel
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.MotionTextButton

@Composable
internal fun DeliveryControl(state: ScreenState, actions: AppActions, daily: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val model = viewModel<AureusViewModel>()
    val enabled = if (daily) state.snapshot.dailyReminder else state.snapshot.notificationPreferences.enabled
    var blocker by remember { mutableStateOf(notificationBlocker(context)) }
    var requestedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val available = !state.busy && requestedFor == null

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        blocker = notificationBlocker(context)
        if (blocker == null) {
            denied = false
            error = null
        }
    }

    fun save(value: Boolean, generation: String) {
        if (generation != state.ready.generation) return
        if (state.busy) {
            error = "Aureus masih menyimpan perubahan. Coba lagi sebentar."
            return
        }
        error = null
        if (value == enabled) return
        actions.write(if (value) "Pengingat diaktifkan" else "Pengingat dijeda") {
            if (daily) setDailyReminder(value, generation) else setNotificationsEnabled(value, generation)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val generation = requestedFor
        requestedFor = null
        if (generation != null && generation == state.ready.generation) {
            val wasBlocked = blocker != null
            blocker = notificationBlocker(context)
            denied = !granted || blocker != null
            if (!denied && !enabled) {
                save(true, generation)
            } else if (!denied && wasBlocked && lifecycle.currentState == Lifecycle.State.RESUMED) {
                // A grant without a pause, or after a blocked resume, missed MainActivity's refresh.
                model.refresh()
            }
        }
    }

    fun enable() {
        if (!available) return
        val generation = state.ready.generation
        error = null
        blocker = notificationBlocker(context)
        if (blocker == null) {
            save(true, generation)
        } else if (Build.VERSION.SDK_INT >= 33 && blocker == Blocker.Permission) {
            requestedFor = generation
            try {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } catch (_: RuntimeException) {
                requestedFor = null
                denied = true
                error = "Tidak bisa meminta izin. Buka setelan notifikasi Android."
            }
        } else {
            denied = true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreferenceSwitch(if (daily) "Ingatkan mencatat pukul 20.00" else "Ingatkan 2 hari sebelumnya",
            enabled, available, feedbackOnCommit = true) {
            if (it) enable() else save(false, state.ready.generation)
        }
        if (requestedFor != null) Note("Menunggu izin Android")
        if (!daily) Note("Pukul 09.00 untuk semua langganan aktif.")
        val blocked = blocker
        if (blocked != null && (enabled || denied || blocked == Blocker.Unknown)) {
            InlineError(when {
                blocked == Blocker.Unknown -> blocked.message
                daily && enabled -> "Pilihan Anda tersimpan, tetapi pengingat pukul 20.00 tidak akan terkirim. ${blocked.message}"
                daily -> "Pengingat pukul 20.00 belum aktif. ${blocked.message}"
                else -> "Android memblokir pengingat. Izinkan notifikasi Aureus dan periksa saluran Pengingat Aureus."
            })
            if (enabled && blocked == Blocker.Permission) {
                MotionTextButton(tapSound = true, onClick = { enable() }, enabled = available) { Text("Izinkan notifikasi") }
            }
            MotionTextButton(tapSound = true, onClick = {
                if (!openNotificationSettings(context)) {
                    error = "Buka Setelan Android, lalu pilih Aplikasi, Aureus, dan Notifikasi."
                }
            }) { Text("Buka setelan notifikasi") }
        }
        error?.let { InlineError(it) }
    }
}

private enum class Blocker(val message: String) {
    Permission("Izinkan Aureus mengirim notifikasi di Android."),
    App("Aktifkan notifikasi Aureus di setelan Android."),
    Channel("Aktifkan saluran Pengingat Aureus di setelan notifikasi Android."),
    Unknown("Aureus tidak bisa memeriksa izin notifikasi."),
}

private fun notificationBlocker(context: Context): Blocker? = try {
    when {
        AndroidReminderScheduler.canNotify(context) -> null
        Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED -> Blocker.Permission
        !requireNotNull(context.getSystemService(NotificationManager::class.java)).areNotificationsEnabled() -> Blocker.App
        else -> Blocker.Channel
    }
} catch (_: RuntimeException) {
    Blocker.Unknown
}

private fun openNotificationSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 26) {
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (runCatching { context.startActivity(app) }.isSuccess) return true
    }
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    return runCatching { context.startActivity(details) }.isSuccess
}
