package com.aureus.moneytracking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState

@Composable
internal fun MigrationScreen(state: LedgerState, busy: Boolean, error: String?, onRetry: () -> Unit,
    onAccept: () -> Unit, onImport: () -> Unit, onArchive: () -> Unit) {
    var accepting by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (state) {
            LedgerState.Loading -> {
                PageHeading("Membuka Aureus", "Memeriksa penyimpanan sebelum menampilkan catatan.")
                CircularProgressIndicator()
                Text("Data tidak dianggap kosong bila proses ini gagal.")
                OutlinedButton(onClick = onRetry, enabled = !busy) { Text("Coba lagi") }
            }
            is LedgerState.MigrationReview -> {
                PageHeading("Periksa perpindahan data", "Sumber: ${state.source}")
                Text("Perubahan berikut diperlukan agar data lama dapat digunakan. Periksa sebelum menyetujui. Arsip sumber asli tetap disimpan.")
                state.notices.forEach { notice ->
                    Text(notice.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(notice.message)
                    HorizontalDivider()
                }
                ErrorNotice(error)
                Button(onClick = { accepting = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Tinjau dan lanjutkan") }
            }
            is LedgerState.Recovery -> {
                PageHeading("Data perlu dipulihkan")
                Text(state.message)
                Text("Pencatatan dinonaktifkan agar sumber data tidak tertimpa. Coba baca ulang, simpan arsip asli, atau pilih backup yang valid.")
                state.issues.forEach { issue ->
                    Text(issue.path, style = MaterialTheme.typography.labelSmall)
                    Text(issue.message, color = MaterialTheme.colorScheme.error)
                }
                ErrorNotice(error)
                Button(onClick = onRetry, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Coba baca ulang") }
            }
            is LedgerState.Ready -> Unit
        }
        OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Pulihkan dari backup JSON") }
        TextButton(onClick = onArchive, enabled = !busy) { Text("Bagikan arsip migrasi asli") }
        Text("Tidak ada penghapusan otomatis. Memilih berkas belum mengganti data.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp))
    }
    if (accepting) AlertDialog(onDismissRequest = { if (!busy) accepting = false },
        title = { Text("Setujui perpindahan data?") }, text = {
            Column { Text("Aureus akan menyimpan data dengan perubahan yang telah ditampilkan. Arsip sumber asli tetap tersedia. Catatan otomatis yang jatuh tempo akan diproses setelah penyimpanan berhasil."); ErrorNotice(error) }
        }, confirmButton = { TextButton(onClick = onAccept, enabled = !busy) { Text(if (busy) "Menyimpan…" else "Setujui") } },
        dismissButton = { TextButton(onClick = { accepting = false }, enabled = !busy) { Text("Kembali") } })
}

@Composable
internal fun RestoreConfirmation(preview: BackupPreview, current: LedgerSnapshot?, busy: Boolean, error: String?,
    onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Ganti seluruh data dengan backup?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Backup ${preview.version}", style = MaterialTheme.typography.titleMedium)
                if (current == null) Text("Data saat ini belum dapat dibaca. Penggantian akan menimpa penyimpanan native yang ada, bukan menggabungkan atau memperbaiki sebagian data. Arsip migrasi tetap disimpan.")
                else Text("Saat ini\n${current.transactions.size} transaksi · ${current.subscriptions.size} langganan · ${current.notifications.size} pengingat")
                Text("Dari backup\n${preview.snapshot.transactions.size} transaksi · ${preview.snapshot.subscriptions.size} langganan · ${preview.snapshot.notifications.size} pengingat")
                preview.warnings.forEach { Text(it) }
                Text("Seluruh transaksi, kategori, langganan, dan pengingat saat ini akan diganti. Pengiriman pengingat dinonaktifkan. Tindakan ini tidak dapat dibatalkan tanpa backup lain.")
                ErrorNotice(error)
            }
        }, confirmButton = { TextButton(onClick = onConfirm, enabled = !busy) {
            Text(if (busy) "Memulihkan…" else "Ganti seluruh data", color = MaterialTheme.colorScheme.error)
        } }, dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Batal") } })
}
