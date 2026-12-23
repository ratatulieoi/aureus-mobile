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

internal fun LazyListScope.gate(state: LedgerState.Recovery, actions: AppActions, enabled: Boolean) {
    item {
        ScreenHeader("Pemulihan data", showLogo = true)
        InlineError(state.message, Modifier.padding(vertical = 8.dp))
        SupportingText("Jangan hapus aplikasi atau datanya. Coba buka kembali data di perangkat ini sebelum memilih cadangan lain.")
    }
    item {
        val tap = rememberTapSound()
        PrimaryButton("Coba lagi", { tap(); actions.retry() }, enabled = enabled)
    }
}

@Composable
internal fun SnapshotSummary(data: LedgerSnapshot) {
    SupportingText(
        "${data.transactions.size} transaksi, ${data.accounts.size} akun, ${data.templates.size} favorit\n" +
            "${data.categories.expense.size + data.categories.income.size} kategori, ${data.budgets.size} anggaran\n" +
            "${data.subscriptions.size} langganan, ${data.notifications.size} aturan pengingat",
    )
    val latest = remember(data) { data.transactions.maxOfOrNull { it.date } }
    if (latest != null) SupportingText("Transaksi terakhir: ${latest.atZone(ZoneId.systemDefault()).toLocalDate()}.")
    SupportingText("Awal bulan tanggal ${data.monthStartDay}.")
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
    val tap = rememberTapSound()
    val cancel = { if (!busy) { tap(); onCancel() } }
    BackHandler { if (!busy) onCancel() }
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ScreenHeader(if (openFolder == null) "Periksa cadangan" else "Data Aureus ditemukan", onBack = cancel)
            SectionLabel("Isi cadangan ${preview.version}", Modifier.padding(top = 20.dp, bottom = 8.dp))
            SnapshotSummary(preview.snapshot)
        }
        item {
            SectionLabel("Data yang akan diganti", Modifier.padding(top = 12.dp, bottom = 8.dp))
            when (expected) {
                is LedgerState.Ready -> SnapshotSummary(expected.snapshot)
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
            PrimaryButton(if (openFolder == null) "Pulihkan cadangan" else "Buka data ini", { tap(); confirming = true }, Modifier.padding(top = 12.dp), enabled = !busy)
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
                        "Semua data Aureus saat ini akan diganti dengan isi cadangan. Pengingat langganan akan dinonaktifkan. Tindakan ini tidak bisa dibatalkan.",
                    )
                    SlideConfirm(
                        enabled = !busy,
                        onConfirmed = {
                            confirming = false
                            if (openFolder == null) actions.restore(preview, expected) else openFolder()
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
