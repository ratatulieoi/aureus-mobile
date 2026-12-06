package com.aureus.moneytracking.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.LedgerQueries
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun HistoryScreen(snapshot: LedgerSnapshot, zone: ZoneId, onEdit: (Transaction) -> Unit) {
    var query by remember { mutableStateOf(HistoryQuery()) }
    var monthOpen by remember { mutableStateOf(false) }
    var typeOpen by remember { mutableStateOf(false) }
    var categoryOpen by remember { mutableStateOf(false) }
    val rows by produceState<List<Transaction>?>(null, snapshot, query, zone) {
        value = null
        value = withContext(Dispatchers.Default) { LedgerQueries.history(snapshot, query, zone) }
    }
    val filterType = query.type
    val categories by produceState<List<String>>(emptyList(), snapshot, filterType) {
        value = withContext(Dispatchers.Default) {
            val catalog = when (filterType) {
                TransactionType.INCOME -> snapshot.categories.income
                TransactionType.EXPENSE -> snapshot.categories.expense
                null -> snapshot.categories.income + snapshot.categories.expense
            }
            (catalog + snapshot.transactions.filter { filterType == null || it.type == filterType }.map { it.category }).distinct()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeading("Riwayat")
        OutlinedTextField(value = query.text, onValueChange = { query = query.copy(text = it) },
            label = { Text("Cari deskripsi atau kategori") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { monthOpen = true }) { Text(query.month?.format(MonthFormat) ?: "Semua bulan") }
            Column {
                OutlinedButton(onClick = { typeOpen = true }) { Text(query.type?.label() ?: "Semua jenis") }
                DropdownMenu(expanded = typeOpen, onDismissRequest = { typeOpen = false }) {
                    DropdownMenuItem(text = { Text("Semua jenis") }, onClick = { query = query.copy(type = null, category = null); typeOpen = false })
                    TransactionType.entries.forEach { type ->
                        DropdownMenuItem(text = { Text(type.label()) }, onClick = { query = query.copy(type = type, category = null); typeOpen = false })
                    }
                }
            }
            Column {
                OutlinedButton(onClick = { categoryOpen = true }) { Text(query.category ?: "Semua kategori") }
                DropdownMenu(expanded = categoryOpen, onDismissRequest = { categoryOpen = false }) {
                    DropdownMenuItem(text = { Text("Semua kategori") }, onClick = { query = query.copy(category = null); categoryOpen = false })
                    categories.forEach { category ->
                        DropdownMenuItem(text = { Text(category) }, onClick = { query = query.copy(category = category); categoryOpen = false })
                    }
                }
            }
        }
        if (query != HistoryQuery()) TextButton(onClick = { query = HistoryQuery() }) { Text("Hapus filter") }
        val result = rows
        LazyColumn(Modifier.weight(1f)) {
            if (result == null) item { Text("Memuat riwayat…", Modifier.padding(vertical = 24.dp)) }
            else if (result.isEmpty()) item {
                PageHeading(if (snapshot.transactions.isEmpty()) "Belum ada catatan" else "Tidak ada hasil",
                    if (snapshot.transactions.isEmpty()) "Gunakan Catat untuk menambah transaksi pertama." else "Coba kata lain atau hapus filter.")
            }
            else result.groupBy { it.date.atZone(zone).toLocalDate() }.forEach { (day, transactions) ->
                item(key = "header:$day") { Text(day.format(DayFormat), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 20.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(transactions, key = { "transaction:${it.id}" }) { transaction ->
                    Column(Modifier.fillMaxWidth().clickable { onEdit(transaction) }.padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(transaction.description, style = MaterialTheme.typography.titleMedium)
                        Text("${transaction.type.label()} · ${transaction.category}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(rupiah(transaction.amount), style = MaterialTheme.typography.bodyLarge)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    if (monthOpen) MonthPicker(query.month ?: YearMonth.now(), { monthOpen = false },
        onAll = { query = query.copy(month = null); monthOpen = false }) {
        query = query.copy(month = it); monthOpen = false
    }
}
