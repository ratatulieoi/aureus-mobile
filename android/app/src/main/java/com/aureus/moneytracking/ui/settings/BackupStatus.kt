package com.aureus.moneytracking.ui.settings

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.domain.INDONESIAN
import com.aureus.moneytracking.storage.LedgerFolder
import com.aureus.moneytracking.storage.StorageStatus
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val LOCAL_WARNING = "Catatan hilang jika aplikasi atau datanya dihapus."

internal enum class BackupState(val summary: String, val description: String, val art: String) {
    Local("Tanpa folder", "Nonaktif · Data hanya di aplikasi", "phone"),
    Checking("Memeriksa…", "Memeriksa folder…", "clock"),
    Current("Folder aktif", "Aktif · Data tersimpan di folder", "shield"),
    Failed("Periksa folder", "Isi folder belum terverifikasi", "tools"),
    CsvFailed("Periksa CSV", "Data tersimpan · CSV gagal diperbarui", "bill"),
}

internal fun StorageStatus.backupState(ready: LedgerState.Ready): BackupState = when {
    folder == null -> BackupState.Local
    issue != null -> if (backup?.source === ready) BackupState.CsvFailed else BackupState.Failed
    backup?.source !== ready -> BackupState.Checking
    else -> BackupState.Current
}

private val backupTime = DateTimeFormatter.ofPattern("d MMM uuuu, HH.mm", INDONESIAN)
private val shortDate = DateTimeFormatter.ofPattern("d MMM uuuu", INDONESIAN)

internal fun backupDate(instant: Instant, zone: ZoneId): String = backupTime.format(instant.atZone(zone))

// An automatic renewal can be newer than the last transaction the user entered.
internal fun LedgerSnapshot.lastManualDate(zone: ZoneId): String? = transactions.asSequence()
    .filterNot { it.subscriptionId != null && it.recordedOn == null && it.id.startsWith("renewal_") }
    .maxOfOrNull { it.date }?.atZone(zone)?.format(shortDate)

@Composable
internal fun FolderLocation(dir: Uri) {
    val context = LocalContext.current
    val path by produceState("Membaca lokasi…", dir) {
        value = withContext(Dispatchers.IO) {
            try {
                LedgerFolder(context.contentResolver, dir).displayPath(context, dir)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                "Lokasi folder tidak dapat dibaca"
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.glyph_folder), "Lokasi folder", Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
        Text(path, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun BackupStatusPanel(state: ScreenState, status: StorageStatus, mode: BackupState) {
    val colors = MaterialTheme.colorScheme
    val verified = status.backup?.takeIf { it.source === state.ready }
    val latest = remember(state.ready, state.zone) { state.snapshot.lastManualDate(state.zone) }
    PreferencePanel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ArtBadge(mode.art)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                SectionLabel("Penyimpanan di folder")
                Text(mode.description, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium, color = when (mode) {
                        BackupState.Current -> colors.tertiary
                        BackupState.Checking -> colors.primary
                        else -> colors.error
                    })
            }
        }
        if (status.folder != null) FolderLocation(status.folder)
        else SupportingText(LOCAL_WARNING)
        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (verified != null) StorageDetail("Terakhir disimpan", backupDate(verified.exportedAt, state.zone))
            StorageDetail(if (verified == null) "Di aplikasi" else "Isi Data.aureus",
                "${groupDigits(state.snapshot.transactions.size.toString())} transaksi")
            StorageDetail("Transaksi manual terakhir", latest ?: "Belum ada")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageDetail(label: String, value: String) {
    FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}
