package com.aureus.moneytracking.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.design.*
import java.time.ZoneId

internal fun LazyListScope.gate(state: LedgerState, actions: AppActions, enabled: Boolean) {
    when (state) {
        is LedgerState.MigrationReview -> {
            item {
                ScreenHeader("Tinjau data lama", showLogo = true)
                val source = when (state.source) {
                    "legacy-arrays" -> "Daftar transaksi dan langganan lama"
                    "empty" -> "Penyimpanan lama tanpa catatan"
                    else -> state.source
                }
                SectionLabel("Sumber: $source", Modifier.padding(vertical = 8.dp))
                SupportingText("Aureus perlu menyesuaikan data ini sebelum bisa membukanya. Periksa setiap perubahan. Arsip asli tetap tersimpan.")
            }
            notices(state.notices)
            item {
                PrimaryButton("Setujui dan pindahkan data", { actions.acceptMigration(state) }, enabled = enabled)
            }
        }
        is LedgerState.Recovery -> {
            item {
                ScreenHeader("Pemulihan data", showLogo = true)
                InlineError(state.message, Modifier.padding(vertical = 8.dp))
                SupportingText("Jangan hapus aplikasi atau datanya. Coba buka kembali data di perangkat ini sebelum memilih cadangan lain.")
            }
            notices(state.issues)
            item { PrimaryButton("Coba lagi", actions::retry, enabled = enabled) }
        }
        else -> Unit
    }
}

private fun LazyListScope.notices(notices: List<MigrationNotice>) {
    items(notices) { notice ->
        LedgerRow(notice.message, subtitle = notice.path)
    }
}

@Composable
internal fun SnapshotSummary(data: LedgerSnapshot, settings: Boolean = true) {
    SupportingText(
        "${data.transactions.size} transaksi, ${data.accounts.size} akun, ${data.templates.size} favorit\n" +
            "${data.categories.expense.size + data.categories.income.size} kategori, ${data.budgets.size} anggaran\n" +
            "${data.subscriptions.size} langganan, ${data.notifications.size} aturan pengingat",
    )
    val latest = remember(data) { data.transactions.maxOfOrNull { it.date } }
    if (latest != null) SupportingText("Transaksi terakhir: ${latest.atZone(ZoneId.systemDefault()).toLocalDate()}.")
    if (settings) {
        SupportingText("Awal bulan tanggal ${data.monthStartDay}.")
    }
}

@Composable
internal fun PreviewPage(
    review: RestoreReview,
    actions: AppActions,
    busy: Boolean,
    onCancel: () -> Unit,
    openFolder: (() -> Unit)? = null,
) {
    val preview = review.preview
    val expected = review.expected
    var confirming by remember(review) { mutableStateOf(false) }
    val cancel = { if (!busy) onCancel() }
    BackHandler(onBack = cancel)
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader(if (openFolder == null) "Periksa cadangan" else "Data Aureus ditemukan", onBack = cancel)
            SectionLabel("Isi cadangan ${preview.version}", Modifier.padding(top = 20.dp, bottom = 8.dp))
            SnapshotSummary(preview.snapshot, settings = preview.version == BACKUP_VERSION)
        }
        item {
            SectionLabel("Data yang akan diganti", Modifier.padding(top = 12.dp, bottom = 8.dp))
            when (expected) {
                is LedgerState.Ready -> SnapshotSummary(expected.snapshot)
                is LedgerState.MigrationReview -> SupportingText("Aureus akan memakai cadangan ini, bukan data lama dari ${expected.source}.")
                else -> SupportingText("Aureus belum bisa memeriksa jumlah data di perangkat ini. Pemulihan mengganti data tersebut, bukan menggabungkannya.")
            }
        }
        item { SectionLabel("Sebelum melanjutkan", Modifier.padding(top = 12.dp)) }
        if (openFolder != null) item {
            SupportingText("Jika data perangkat lebih baru, batalkan dan simpan ke folder lain dahulu. Aureus akan memperbarui Data.aureus dan Transaksi.csv di folder yang dipilih.")
        }
        items(preview.warnings) { warning -> Text(warning, style = MaterialTheme.typography.bodyMedium) }
        item {
            SupportingText(
                "Aturan pengingat dalam cadangan ikut dipulihkan. Aktifkan kembali notifikasi di Pengingat langganan. " +
                    "Izin Android tidak ikut dipindahkan.",
            )
        }
        item {
            PrimaryButton(if (openFolder == null) "Pulihkan cadangan" else "Buka data ini", { confirming = true }, Modifier.padding(top = 12.dp), enabled = !busy)
            TextButton(onClick = cancel, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Batal") }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Ganti semua data?") },
            text = {
                Text(
                    "Semua data Aureus saat ini akan diganti dengan isi cadangan. Notifikasi pengingat akan dinonaktifkan. Tindakan ini tidak bisa dibatalkan.",
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Batal") } },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirming = false
                        if (openFolder == null) actions.restore(preview, expected) else openFolder()
                    },
                ) { Text("Ya, ganti semua data", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}
