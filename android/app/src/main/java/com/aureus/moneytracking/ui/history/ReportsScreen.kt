package com.aureus.moneytracking.ui.history

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.categoryLabel
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class CsvRequest(val ready: LedgerState.Ready, val month: YearMonth, val zone: ZoneId)

@Composable
internal fun ReportsScreen(
    state: ScreenState, actions: AppActions, bottomPadding: Dp, result: MutableState<Result<MonthReport>?>,
) {
    val tap = rememberTapSound()
    val month = state.reportMonth
    val context = LocalContext.current
    val files = remember(context) { BackupFiles(context) }
    val scope = rememberCoroutineScope()
    val generation by rememberUpdatedState(state.ready.generation)
    // Keep the requested snapshot out of the Bundle. A recreated picker must not export different data.
    var saving by remember { mutableStateOf<CsvRequest?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    fun runFile(failure: String, block: suspend () -> Unit) {
        if (working) return
        error = null
        status = null
        working = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                error = "Akses berkas ditolak. Pilih lokasi lain atau coba simpan CSV."
            } catch (_: Exception) {
                error = failure
            } finally {
                working = false
            }
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val request = saving
        saving = null
        if (uri == null) return@rememberLauncherForActivityResult
        when {
            request == null -> error = "Proses terputus. Ulangi penyimpanan CSV."
            request.ready.generation != generation -> error = "Data telah diganti. Ekspor kembali laporan yang ditampilkan."
            else -> runFile("CSV gagal disimpan. Periksa ruang penyimpanan atau pilih lokasi lain.") {
                files.saveCsv(uri, request.ready.snapshot, request.month, request.zone)
                status = "CSV ${monthLabel(request.month)} tersimpan."
            }
        }
    }

    fun export(share: Boolean) {
        if (state.busy || working || saving != null) return
        tap()
        val request = CsvRequest(state.ready, month, state.zone)
        error = null
        status = null
        if (share) {
            runFile("CSV tidak bisa dibagikan. Coba simpan berkasnya.") {
                val intent = files.shareCsv(request.ready.snapshot, request.month, request.zone)
                if (request.ready.generation == generation) context.startActivity(intent)
                else error = "Data telah diganti. Ekspor kembali laporan yang ditampilkan."
            }
        } else {
            saving = request
            try {
                saver.launch("laporan-$month.csv")
            } catch (_: Exception) {
                saving = null
                error = "Pemilih berkas tidak bisa dibuka. Periksa aplikasi berkas di perangkat ini."
            }
        }
    }

    var type by rememberSaveable { mutableStateOf(EXPENSE) }
    var selected by rememberSaveable(month) { mutableStateOf<String?>(null) }
    var detail by rememberSaveable(month) { mutableStateOf<String?>(null) }
    var csv by rememberSaveable { mutableStateOf(false) }
    val tick = rememberSwitchSound()
    fun switch() {
        tick()
        type = if (type == EXPENSE) INCOME else EXPENSE
        selected = null
    }
    fun select(name: String) {
        tick()
        selected = name.takeUnless { it == selected }
    }
    fun drill(name: String) {
        actions.showHistory(HistoryQuery(month = month, type = type, category = name))
    }
    LedgerList(
        state, month, bottomPadding, background = if (isNight) Color(0xFF0C1D26) else Color(0xFFE4F4EC),
        result = result,
        load = { monthReport(state.snapshot, month, state.now, state.zone) },
        header = { report ->
            Column {
                LedgerHeader("Laporan", month, YearMonth.from(state.today), actions::setReportMonth) {
                    MotionIconButton(tapSound = true, onClick = { csv = true }, modifier = Modifier.size(40.dp)
                        .background(ledgerPanel, RoundedCornerShape(20.dp))) {
                        Icon(painterResource(R.drawable.glyph_download), "Ekspor CSV", Modifier.size(20.dp))
                    }
                }
                if (report != null) {
                    ReportChart(report, type, month, state.today, selected, ::select, ::switch)
                }
            }
        },
    ) { report ->
        if (report.count == 0) item(key = "header:empty") {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Belum ada transaksi bulan ini")
                Text("Tidak ada transaksi pada ${monthLabel(month)}. Pilih bulan lain atau ketuk + untuk mencatat transaksi.")
            }
        }
        report.budget?.let { budget ->
            item(key = "header:budget") { BudgetGoal(budget) { actions.open(Page.BUDGETS) } }
        }
        val groups = if (type == EXPENSE) report.spending else report.earnings
        val total = if (type == EXPENSE) report.expense else report.income
        item(key = "header:ranking") {
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp),  verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Per kategori", Modifier.weight(1f))
                val source = remember { MutableInteractionSource() }
                FilledTonalButton(onClick = ::switch, shape = RoundedCornerShape(14.dp),
                    interactionSource = source, modifier = Modifier.pressMotion(source),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface,
                    )) {
                    Text(type.label)
                    Icon(Icons.Outlined.SwapVert, "Ganti jenis laporan", Modifier.size(18.dp).flipWhen(type == INCOME))
                }
            }
            if (groups.isEmpty()) Text("Belum ada ${type.label.lowercase()}.")
        }
        itemsIndexed(groups, key = { _, category -> "category:$type:${category.name}" }) { index, category ->
            val name = category.name
            val shape = RoundedCornerShape(
                topStart = if (index == 0) 20.dp else 0.dp,
                topEnd = if (index == 0) 20.dp else 0.dp,
                bottomStart = if (index == groups.lastIndex) 20.dp else 0.dp,
                bottomEnd = if (index == groups.lastIndex) 20.dp else 0.dp,
            )
            Column(Modifier.fillMaxWidth().clip(shape).background(ledgerPanel)
                .animateContentSize(tween(200))) {
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 15.dp), color = MaterialTheme.colorScheme.outlineVariant)
                CategoryRank(index, category, total, selected == name, { select(name) }, { drill(name) })
                if (selected == name) {
                    Column(Modifier.revealPanel(name)) {
                        for (row in report.previews[type to name].orEmpty()) {
                            LedgerEntry(
                                row.description, subtitle = row.categoryKey.categoryLabel,
                                art = categoryArt(state.snapshot, row.categoryKey, row.type),
                                onClick = { tap(); detail = row.id },
                            ) { TransactionAmount(row) }
                        }
                        val source = remember { MutableInteractionSource() }
                        TextButton(onClick = { drill(name) }, interactionSource = source,
                            modifier = Modifier.fillMaxWidth().pressMotion(source)) {
                            Text("Lihat ${category.count} transaksi di Riwayat")
                        }
                    }
                }
            }
        }
        item(key = "header:totals") { ReportTotals(report) }
        item(key = "header:export") {
            Column(Modifier.padding(top = 16.dp)) {
                LedgerRow("Penyimpanan lokal", icon = Icons.Outlined.Folder, onClick = { actions.open(Page.STORAGE) })
                LedgerRow("Ekspor CSV · ${monthLabel(month)}", icon = Icons.Outlined.Download, onClick = { tap(); csv = true })
            }
        }
    }
    SelectedTransaction(state, actions, detail) { detail = null }
    if (csv) AureusSheet("Ekspor CSV", onDismiss = { if (!working) csv = false }, guardDismissal = working) {
        Text("${monthLabel(month)} · ${state.snapshot.transactions.count { YearMonth.from(it.date.atZone(state.zone)) == month }} transaksi",
            style = MaterialTheme.typography.titleMedium)
        Text("Hanya transaksi dan ringkasan bulan kalender, bukan periode tanggal gajian.", style = MaterialTheme.typography.bodySmall)
        Text(
            "CSV berisi data keuangan tanpa enkripsi. Bagikan hanya kepada orang yang Anda percaya.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val hasRows = remember(state.snapshot, month, state.zone) {
            state.snapshot.transactions.any { YearMonth.from(it.date.atZone(state.zone)) == month }
        }
        if (!hasRows) Text("Belum ada transaksi bulan ini.")
        val enabled = hasRows && !state.busy && !working && saving == null
        PrimaryButton("Simpan CSV", onClick = { export(share = false) }, enabled = enabled)
        val source = remember { MutableInteractionSource() }
        OutlinedButton(
            onClick = { export(share = true) }, interactionSource = source,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source, enabled),
            enabled = enabled, shape = MaterialTheme.shapes.medium,
        ) { Text("Bagikan CSV") }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { InlineError(it) }
        status?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportTotals(report: MonthReport) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Arus kas", Modifier.weight(1f))
            RollingText("${report.count} transaksi", style = MaterialTheme.typography.bodySmall)
        }
        for (type in listOf(INCOME, EXPENSE)) {
            val income = type == INCOME
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(type.label, style = MaterialTheme.typography.bodyMedium)
                MoneyText(if (income) report.income else report.expense,
                    Modifier.testTag(if (income) "report.income" else "report.expense"),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onSurface)
            }
        }
        HorizontalDivider()
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Selisih", style = MaterialTheme.typography.bodyMedium)
            MoneyText(report.net, Modifier.testTag("report.net"), signed = true,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp))
        }
        report.previousNet?.let { previous ->
            RollingText("Bulan sebelumnya: ${rupiah(previous, signed = true)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (report.hasTransfers) Text("Hanya biaya transfer yang dihitung sebagai pengeluaran.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
