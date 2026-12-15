package com.aureus.moneytracking.ui.updates

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.LedgerRow
import com.aureus.moneytracking.ui.design.PrimaryButton
import com.aureus.moneytracking.ui.design.SectionLabel
import com.aureus.moneytracking.update.AndroidUpdater
import com.aureus.moneytracking.update.UpdatePhase
import com.aureus.moneytracking.update.UpdateState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun UpdateNotice(state: UpdateState) {
    val release = state.available ?: return
    val updater = AndroidUpdater.get(LocalContext.current)
    LedgerRow(
        title = updatePhaseLabel(state.phase),
        subtitle = "Aureus ${release.versionName} · ${updateSize(release.sizeBytes)}. Ketuk untuk melihat pembaruan.",
        icon = Icons.Outlined.SystemUpdate,
        onClick = updater::open,
    )
}

@Composable
fun UpdateSettings(state: UpdateState) {
    val context = LocalContext.current
    val updater = AndroidUpdater.get(context)
    var notificationDenied by rememberSaveable { mutableStateOf(false) }
    var notificationError by rememberSaveable { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationDenied = !granted
        notificationError = null
        updater.refreshNotifications()
    }
    val notificationSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        updater.refreshNotifications()
    }
    val canRequestNotifications = Build.VERSION.SDK_INT >= 33 && !notificationDenied &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    val zone = ZoneId.systemDefault()
    val checkedAt = remember(state.lastCheckedAt, zone) {
        if (state.lastCheckedAt <= 0) "Belum pernah diperiksa" else {
            val date = DateTimeFormatter.ofPattern("d MMMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))
                .withZone(zone).format(Instant.ofEpochMilli(state.lastCheckedAt))
            "Terakhir diperiksa $date"
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Pembaruan Aureus")
        Text("Versi terpasang ${state.installedVersion}", style = MaterialTheme.typography.titleMedium)
        state.available?.let { release ->
            Text("Versi baru ${release.versionName}", style = MaterialTheme.typography.bodyLarge)
            ContextText("Ukuran unduhan ${updateSize(release.sizeBytes)}")
        }
        UpdateStatus(state)
        ContextText(checkedAt)
        TextButton(
            onClick = updater::check,
            enabled = !state.busy && state.phase != UpdatePhase.METERED,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Periksa pembaruan") }
        if (state.available != null || state.phase == UpdatePhase.ERROR) {
            TextButton(onClick = updater::open, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (state.phase == UpdatePhase.ERROR) "Lihat masalah pembaruan" else "Lihat pembaruan")
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                value = state.automatic,
                role = Role.Switch,
                onValueChange = updater::setAutomatic,
            ).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Periksa otomatis", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = state.automatic, onCheckedChange = null)
        }
        ContextText("Pemeriksaan otomatis menghubungi GitHub tanpa mengirim data keuangan. Unduhan dan pemasangan hanya dimulai setelah Anda setuju.")
        if (!state.automatic) ContextText("Pemeriksaan otomatis dimatikan. Anda tetap bisa memeriksa pembaruan secara manual.")

        SectionLabel("Notifikasi opsional", Modifier.padding(top = 12.dp))
        Text(
            if (state.notificationsEnabled) "Notifikasi pembaruan diizinkan" else "Notifikasi pembaruan tidak aktif",
            style = MaterialTheme.typography.bodyLarge,
        )
        ContextText("Tanpa notifikasi, pembaruan tetap dapat dilihat di Beranda dan halaman ini. Izin notifikasi tidak diperlukan untuk memperbarui Aureus.")
        ContextText("Notifikasi pembaruan senyap secara bawaan. Di pengaturan notifikasi Android, Anda bisa mengubah suara atau mematikan kategori Pembaruan Aureus.")
        if (notificationDenied && !state.notificationsEnabled) {
            ContextText("Izin notifikasi belum diberikan. Anda bisa melanjutkan tanpa notifikasi atau mengubahnya sendiri di pengaturan Android.")
        }
        TextButton(
            onClick = {
                notificationError = null
                try {
                    if (canRequestNotifications) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notificationSettings.launch(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                } catch (_: ActivityNotFoundException) {
                    notificationError = "Pengaturan notifikasi tidak bisa dibuka. Anda tetap bisa memperbarui Aureus tanpa notifikasi."
                } catch (_: SecurityException) {
                    notificationError = "Android tidak mengizinkan perubahan ini. Anda tetap bisa memperbarui Aureus tanpa notifikasi."
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(if (canRequestNotifications) "Izinkan notifikasi" else "Atur notifikasi Android")
        }
        notificationError?.let { InlineError(it) }
    }
}

@Composable
fun UpdatePrompt(state: UpdateState) {
    if (!state.showPrompt) return
    val updater = AndroidUpdater.get(LocalContext.current)
    AureusSheet(
        title = "Pembaruan Aureus",
        onDismiss = updater::dismiss,
        footer = { UpdateActions(state, updater) },
    ) {
        Text("Versi terpasang ${state.installedVersion}", style = MaterialTheme.typography.bodyLarge)
        state.available?.let { release ->
            SectionLabel("Versi baru ${release.versionName}")
            ContextText("Ukuran unduhan ${updateSize(release.sizeBytes)}")
        }
        UpdateStatus(state)
        if (state.available != null && state.phase in setOf(UpdatePhase.AVAILABLE, UpdatePhase.READY, UpdatePhase.ERROR)) {
            SectionLabel("Sebelum memasang")
            ContextText(
                "Android mungkin meminta izin \"Izinkan dari sumber ini\" untuk Aureus. Jika setuju, aktifkan izin itu lalu kembali. " +
                    "Anda boleh menolak atau membatalkannya.",
            )
            ContextText("Izin ini tidak memasang pembaruan otomatis. Anda masih harus menyetujui pemasangan di layar Android.")
        }
        state.available?.let { release ->
            SectionLabel("Catatan versi")
            // Release metadata remains literal text, never markup or a clickable link.
            Text(release.notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun UpdateStatus(state: UpdateState) {
    Text(
        updatePhaseLabel(state.phase),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleMedium,
    )
    when (state.phase) {
        UpdatePhase.CHECKING -> LinearProgressIndicator(Modifier.fillMaxWidth())
        UpdatePhase.METERED -> ContextText(
            "Jaringan ini mungkin memakai kuota berbayar. Unduhan berukuran ${state.available?.let { updateSize(it.sizeBytes) } ?: "belum diketahui"}. " +
                "Lanjutkan hanya jika Anda setuju memakai kuota, atau batalkan dan coba lagi melalui Wi-Fi.",
        )
        UpdatePhase.DOWNLOADING -> {
            val total = state.available?.sizeBytes ?: 0
            val progress = updateProgress(state.downloadedBytes, total)
            if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            ContextText(
                "${updateSize(state.downloadedBytes.coerceAtLeast(0))} diunduh" +
                    if (total > 0) " dari ${updateSize(total)}" else "",
            )
        }
        UpdatePhase.VERIFYING -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            ContextText("Aureus memeriksa berkas APK sebelum membuka pemasang Android.")
        }
        UpdatePhase.READY -> ContextText("APK sudah diperiksa. Ketuk Perbarui untuk melanjutkan ke pemasangan Android.")
        UpdatePhase.SETTINGS -> ContextText(
            "Jika Anda setuju, aktifkan \"Izinkan dari sumber ini\" untuk Aureus di pengaturan Android, lalu kembali. " +
                "Anda boleh menolak. Jika dibatalkan, Anda bisa mencoba lagi dari halaman ini.",
        )
        UpdatePhase.INSTALLING -> ContextText(
            "Selesaikan atau batalkan pemasangan di layar Android. Membuka pemasang belum berarti pembaruan sudah terpasang. " +
                "Versi terpasang di atas mengikuti informasi paket Android.",
        )
        UpdatePhase.ERROR -> ContextText("Jika koneksi terputus atau izin Android ditolak, Anda bisa mencoba lagi nanti. Anda tetap bisa memakai Aureus.")
        else -> Unit
    }
    state.message?.takeIf { it.isNotBlank() }?.let { message ->
        if (state.phase == UpdatePhase.ERROR) InlineError(message)
        else Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun UpdateActions(state: UpdateState, updater: AndroidUpdater) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state.phase) {
            UpdatePhase.AVAILABLE, UpdatePhase.READY -> {
                PrimaryButton("Perbarui", updater::update, enabled = state.available != null && !state.busy)
                Later(updater)
            }
            UpdatePhase.METERED -> {
                PrimaryButton("Unduh dengan jaringan ini", updater::confirmMetered)
                TextButton(onClick = updater::cancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Batal") }
            }
            UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.SETTINGS -> {
                TextButton(onClick = updater::cancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Batal") }
            }
            UpdatePhase.ERROR -> {
                PrimaryButton("Coba lagi", updater::retry, enabled = !state.busy)
                Later(updater)
            }
            UpdatePhase.IDLE, UpdatePhase.CURRENT -> {
                PrimaryButton("Periksa pembaruan", updater::check, enabled = !state.busy)
                Later(updater)
            }
            UpdatePhase.CHECKING -> Later(updater)
            UpdatePhase.INSTALLING -> {
                TextButton(onClick = updater::dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Tutup") }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Later(updater: AndroidUpdater) {
    TextButton(onClick = updater::dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Nanti") }
}

@Composable
private fun ContextText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
