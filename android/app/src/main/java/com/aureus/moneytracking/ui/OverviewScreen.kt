package com.aureus.moneytracking.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerSummary
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.LedgerQueries
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun OverviewScreen(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId,
    onType: (TransactionType) -> Unit, onEntry: (TransactionType, String?) -> Unit) {
    var type by remember { mutableStateOf(TransactionType.EXPENSE) }
    var period by remember { mutableStateOf<LedgerPeriod>(LedgerPeriod.Rolling(1)) }
    var periodsOpen by remember { mutableStateOf(false) }
    var monthOpen by remember { mutableStateOf(false) }
    LaunchedEffect(type) { onType(type) }
    val summary by produceState<LedgerSummary?>(null, snapshot, type, period, now, zone) {
        value = null
        value = withContext(Dispatchers.Default) { LedgerQueries.summary(snapshot, type, period, now, zone) }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PageHeading("Ringkasan") }
        item {
            OutlinedButton(onClick = { periodsOpen = true }) {
                Text(when (val p = period) {
                    is LedgerPeriod.Rolling -> if (p.days == 1) "Hari ini" else "${p.days} hari terakhir"
                    is LedgerPeriod.Month -> p.value.format(MonthFormat)
                    LedgerPeriod.AllThroughToday -> "Semua hingga hari ini"
                })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransactionType.entries.forEach { choice ->
                    FilterChip(selected = choice == type, onClick = { type = choice }, label = { Text(choice.label()) })
                }
            }
        }
        item {
            val result = summary
            if (result == null) CircularProgressIndicator() else {
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(type.label(), style = MaterialTheme.typography.labelSmall)
                    Text(rupiah(if (type == TransactionType.EXPENSE) result.expense else result.income),
                        style = MaterialTheme.typography.headlineLarge)
                    Text("${if (type == TransactionType.EXPENSE) "Pemasukan" else "Pengeluaran"}: " +
                        rupiah(if (type == TransactionType.EXPENSE) result.income else result.expense),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Text("Kategori", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            Text("Pilih untuk mencatat. Urutan mengikuti pemakaian sepanjang waktu.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(summary?.categories.orEmpty(), key = { it.name }) { total ->
            Column {
                Column(Modifier.fillMaxWidth().clickable { onEntry(type, total.name) }.padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(total.name, style = MaterialTheme.typography.titleMedium)
                    Text(rupiah(total.amount), style = MaterialTheme.typography.bodyLarge)
                    Text("${total.count} catatan pada periode ini", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
        if (summary?.categories?.isEmpty() == true) item { Text("Belum ada kategori. Tambahkan melalui Pengaturan.") }
    }
    if (periodsOpen) AlertDialog(onDismissRequest = { periodsOpen = false }, title = { Text("Periode ringkasan") },
        text = {
            LazyColumn {
                items(listOf(1, 7, 14, 30, 90, 180, 365)) { days ->
                    TextButton(onClick = { period = LedgerPeriod.Rolling(days); periodsOpen = false }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (days == 1) "Hari ini" else "$days hari terakhir")
                    }
                }
                item { TextButton(onClick = { period = LedgerPeriod.AllThroughToday; periodsOpen = false }) { Text("Semua hingga hari ini") } }
                item { TextButton(onClick = { periodsOpen = false; monthOpen = true }) { Text("Pilih bulan") } }
            }
        }, confirmButton = { TextButton(onClick = { periodsOpen = false }) { Text("Tutup") } })
    if (monthOpen) MonthPicker(YearMonth.from(now.atZone(zone)), { monthOpen = false }) {
        period = LedgerPeriod.Month(it); monthOpen = false
    }
}
