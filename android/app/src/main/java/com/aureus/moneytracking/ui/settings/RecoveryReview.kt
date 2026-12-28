package com.aureus.moneytracking.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.storage.RestoreReview
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.design.*
import java.time.ZoneId

@Composable
internal fun SnapshotSummary(data: LedgerSnapshot) {
    SupportingText(
        "${data.transactions.size} transaksi, ${data.accounts.size} akun, ${data.templates.size} favorit\n" +
            "${data.categories.expense.size + data.categories.income.size} kategori, ${data.budgets.size} anggaran\n" +
            "${data.subscriptions.size} langganan",
    )
    val zone = ZoneId.systemDefault()
    val latest = remember(data, zone) { data.lastManualDate(zone) }
    if (latest != null) SupportingText("Transaksi manual terakhir: $latest")
}

@Composable
internal fun PreviewPage(
    review: RestoreReview,
    actions: AppActions,
    busy: Boolean,
    onCancel: () -> Unit,
    checkFolder: () -> Unit,
) {
    val preview = review.preview
    val expected = review.expected
    var confirming by remember(review) { mutableStateOf(false) }
    val tap = rememberTapSound()
    val cancel = { if (!busy) { tap(); onCancel() } }
    BackHandler { if (!busy) onCancel() }
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader("Periksa data", onBack = cancel)
            SectionLabel("Isi berkas", Modifier.padding(top = 20.dp, bottom = 8.dp))
            preview.exportedAt?.let { SupportingText("Dibuat: ${backupDate(it, ZoneId.systemDefault())}") }
            SnapshotSummary(preview.snapshot)
            if (review.tree == null) {
                SupportingText("Jika penyimpanan sempat terputus, periksa folder asal untuk mencari data terbaru.")
                MotionTextButton(onClick = checkFolder, enabled = !busy, tapSound = true) { Text("Periksa folder asal") }
            } else {
                SupportingText("Folder sudah diperiksa. Periksa jumlah dan tanggal transaksi di atas.")
            }
        }
        item {
            SectionLabel("Data saat ini", Modifier.padding(top = 12.dp, bottom = 8.dp))
            when (expected) {
                is LedgerState.Ready -> SnapshotSummary(expected.snapshot)
                else -> SupportingText("Data saat ini tidak terbaca. Pemulihan akan menggantinya.")
            }
        }
        item {
            SupportingText("Setelah pemulihan, pilih lokasi penyimpanan.")
        }
        items(preview.warnings) { warning -> Text(warning, style = MaterialTheme.typography.bodyMedium) }
        item {
            PrimaryButton("Pulihkan data", { tap(); confirming = true }, Modifier.padding(top = 12.dp), enabled = !busy)
            MotionTextButton(onClick = cancel, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Batal") }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Ganti semua data?") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Semua data akan diganti dengan isi berkas. Pengingat langganan akan nonaktif. Tindakan ini tidak bisa dibatalkan.",
                    )
                    SlideConfirm(
                        enabled = !busy,
                        onConfirmed = {
                            confirming = false
                            actions.restore(review)
                        },
                    )
                }
            },
            confirmButton = {
                MotionTextButton(onClick = { tap(); confirming = false }, enabled = !busy) { Text("Batal") }
            },
        )
    }
}
