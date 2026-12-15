package com.aureus.moneytracking.ui.subscriptions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aureus.moneytracking.platform.AndroidReminderScheduler
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.InlineError

@Composable
internal fun DeliveryControl(state: ScreenState, actions: AppActions, daily: Boolean = false) {
    val context = LocalContext.current
    val enabled = if (daily) state.snapshot.dailyReminder else state.snapshot.notificationPreferences.enabled
    var allowed by remember { mutableStateOf(canNotify(context)) }
    var requestedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val available = !state.busy && requestedFor == null

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = canNotify(context)
        if (allowed == true) {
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
            allowed = canNotify(context)
            denied = !granted || allowed == false
            if (granted && allowed == true) save(true, generation)
        }
    }

    fun enable() {
        if (!available) return
        val generation = state.ready.generation
        error = null
        allowed = canNotify(context)
        if (allowed == true) {
            save(true, generation)
        } else if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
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

    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                value = enabled, enabled = available, role = Role.Switch,
                onValueChange = { if (it) enable() else save(false, state.ready.generation) },
            ),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (daily) "Ingatkan mencatat pukul 20.00" else "Ingatkan 2 hari sebelumnya",
                    style = MaterialTheme.typography.titleMedium)
                if (requestedFor != null) Note("Menunggu izin Android")
                if (!daily) Note("Untuk semua langganan aktif.")
            }
            Switch(enabled, onCheckedChange = null, enabled = available)
        }
        val blocked = allowed == false && (enabled || denied)
        if (allowed == null || blocked) {
            InlineError(
                if (allowed == null) "Aureus tidak bisa memeriksa izin notifikasi."
                else "Android memblokir pengingat. Izinkan notifikasi Aureus dan periksa saluran Pengingat Aureus.",
            )
            if (enabled && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                TextButton(onClick = { enable() }, enabled = available) { Text("Izinkan notifikasi") }
            }
            TextButton(onClick = {
                if (!openNotificationSettings(context)) {
                    error = "Buka Setelan Android, lalu pilih Aplikasi, Aureus, dan Notifikasi."
                }
            }) { Text("Buka setelan notifikasi") }
        }
        error?.let { InlineError(it) }
    }
}

private fun canNotify(context: Context): Boolean? = try {
    AndroidReminderScheduler.canNotify(context)
} catch (_: RuntimeException) {
    null
}

private fun openNotificationSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 26) {
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (runCatching { context.startActivity(app) }.isSuccess) return true
    }
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    return runCatching { context.startActivity(details) }.isSuccess
}
