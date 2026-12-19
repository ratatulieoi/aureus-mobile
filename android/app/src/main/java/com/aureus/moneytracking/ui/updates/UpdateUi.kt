package com.aureus.moneytracking.ui.updates

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.PromptCard
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.AwanArt
import com.aureus.moneytracking.ui.design.PreferenceSwitch
import com.aureus.moneytracking.ui.settings.PreferencePanel
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.PrimaryButton
import com.aureus.moneytracking.ui.design.SectionLabel
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.ui.design.rememberTapSound
import com.aureus.moneytracking.ui.design.MotionTextButton
import com.aureus.moneytracking.update.AndroidUpdater
import com.aureus.moneytracking.update.UpdatePhase
import com.aureus.moneytracking.update.UpdateState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun BoxScope.UpdateNotice(state: UpdateState) {
    val updater = AndroidUpdater.get(LocalContext.current)
    val accessibility = LocalAccessibilityManager.current
    // A modal sheet or dialog takes focus. Give the user the full timeout when it closes.
    val visible = state.showNotice && LocalWindowInfo.current.isWindowFocused
    if (visible) {
        LaunchedEffect(state.lastCheckedAt) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(
                10_000L, containsIcons = true, containsText = true, containsControls = true,
            ) ?: 10_000L)
            updater.dismissNotice()
        }
    }
    PromptCard(visible) {
        val release = state.available ?: return@PromptCard
        Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AwanArt("aureus", Modifier.size(40.dp))
            Column {
                Text("Pembaruan tersedia", style = MaterialTheme.typography.titleMedium)
                ContextText("Aureus ${release.versionName} · ${updateSize(release.sizeBytes)}")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tap = rememberTapSound()
            UpdateTextButton("Nanti", updater::dismissNotice, Modifier)
            PrimaryButton("Unduh sekarang", { tap(); updater.downloadNow() }, Modifier.weight(1f))
        }
    }
}

@Composable
fun UpdateSettings(state: UpdateState) {
    val updater = AndroidUpdater.get(LocalContext.current)
    val tap = rememberTapSound()
    val zone = ZoneId.systemDefault()
    val checkedAt = remember(state.lastCheckedAt, zone) {
        if (state.lastCheckedAt <= 0) "Belum pernah diperiksa" else {
            val date = DateTimeFormatter.ofPattern("d MMMM yyyy, HH.mm", Locale.forLanguageTag("id-ID"))
                .withZone(zone).format(Instant.ofEpochMilli(state.lastCheckedAt))
            "Terakhir diperiksa $date"
        }
    }

    PreferencePanel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AwanArt("aureus", Modifier.size(44.dp))
            Column {
                SectionLabel("Pembaruan Aureus")
                ContextText("Versi terpasang ${state.installedVersion}")
            }
        }
        state.available?.let { release ->
            Text("Versi baru ${release.versionName}", style = MaterialTheme.typography.bodyLarge)
            ContextText("Ukuran unduhan ${updateSize(release.sizeBytes)}")
        }
        UpdateStatus(state)
        ContextText(checkedAt)
        PrimaryButton("Periksa pembaruan", { tap(); updater.check() }, enabled = !state.busy && state.phase != UpdatePhase.METERED)
        if (state.available != null || state.phase == UpdatePhase.ERROR) {
            UpdateTextButton(if (state.phase == UpdatePhase.ERROR) "Lihat masalah pembaruan" else "Lihat pembaruan", updater::open)
        }
    }
    Spacer(Modifier.height(12.dp))
    PreferencePanel {
        PreferenceSwitch("Periksa otomatis", state.automatic, true) { tap(); updater.setAutomatic(it) }
        HorizontalDivider()
        ContextText(if (state.automatic) "Setiap kali Anda membuka Aureus, aplikasi memeriksa pembaruan di GitHub."
            else "Pemeriksaan otomatis dimatikan. Anda tetap bisa memeriksa pembaruan secara manual.")
        ContextText("Aureus tidak mengirim data keuangan ke GitHub. Unduhan hanya dimulai setelah Anda setuju.")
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
            else {
                val displayed = if (motionEnabled()) animateFloatAsState(progress, tween(160), label = "Download") else null
                LinearProgressIndicator(progress = { displayed?.value ?: progress }, modifier = Modifier.fillMaxWidth())
            }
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
    val tap = rememberTapSound()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state.phase) {
            UpdatePhase.AVAILABLE, UpdatePhase.READY -> {
                PrimaryButton("Perbarui", { tap(); updater.update() }, enabled = state.available != null && !state.busy)
                UpdateTextButton("Nanti", updater::dismiss)
            }
            UpdatePhase.METERED -> {
                PrimaryButton("Unduh dengan jaringan ini", { tap(); updater.confirmMetered() })
                UpdateTextButton("Batal", updater::cancel)
            }
            UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.SETTINGS -> {
                UpdateTextButton("Batal", updater::cancel)
            }
            UpdatePhase.ERROR -> {
                PrimaryButton("Coba lagi", { tap(); updater.retry() }, enabled = !state.busy)
                UpdateTextButton("Nanti", updater::dismiss)
            }
            UpdatePhase.IDLE, UpdatePhase.CURRENT -> {
                PrimaryButton("Periksa pembaruan", { tap(); updater.check() }, enabled = !state.busy)
                UpdateTextButton("Nanti", updater::dismiss)
            }
            UpdatePhase.CHECKING -> UpdateTextButton("Nanti", updater::dismiss)
            UpdatePhase.INSTALLING -> UpdateTextButton("Tutup", updater::dismiss)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun UpdateTextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    val tap = rememberTapSound()
    MotionTextButton(onClick = { tap(); onClick() }, modifier = modifier.heightIn(min = 48.dp)) { Text(label) }
}

@Composable
private fun ContextText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
