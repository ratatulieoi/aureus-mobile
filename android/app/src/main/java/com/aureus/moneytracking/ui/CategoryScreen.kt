package com.aureus.moneytracking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.TransactionType

@Composable
internal fun CategoryScreen(catalog: CategoryCatalog, busy: Boolean, error: String?,
    onAdd: (TransactionType, String, () -> Unit) -> Unit,
    onRemove: (TransactionType, String, () -> Unit) -> Unit) {
    var type by remember { mutableStateOf(TransactionType.EXPENSE) }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    val categories = if (type == TransactionType.INCOME) catalog.income else catalog.expense
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { PageHeading("Kategori", "Menghapus kategori tidak menghapus atau mengganti riwayat.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransactionType.entries.forEach { choice -> FilterChip(selected = type == choice,
                    enabled = !busy, onClick = { type = choice }, label = { Text(choice.label()) }) }
            }
        }
        item {
            OutlinedTextField(value = name, onValueChange = { name = it }, enabled = !busy,
                label = { Text("Nama kategori baru") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            Button(onClick = { onAdd(type, name) { name = "" } }, enabled = !busy && name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Menyimpan…" else "Tambah kategori") }
            ErrorNotice(error)
        }
        items(categories, key = { it }) { category ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(category, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                TextButton(onClick = { deleting = category }, enabled = !busy) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            }
            HorizontalDivider()
        }
        item {
            Text("Langganan adalah kategori sistem untuk catatan otomatis. Kategori tersebut tidak dapat ditambahkan atau dihapus secara manual.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp))
        }
    }
    deleting?.let { category -> AlertDialog(onDismissRequest = { if (!busy) deleting = null },
        title = { Text("Hapus kategori $category?") }, text = {
            Column { Text("Riwayat dengan kategori ini tetap tersimpan dan masih bisa dicari. Kategori tidak lagi ditawarkan untuk catatan baru."); ErrorNotice(error) }
        }, confirmButton = { TextButton(onClick = { onRemove(type, category) { deleting = null } }, enabled = !busy) {
            Text("Hapus kategori", color = MaterialTheme.colorScheme.error)
        } }, dismissButton = { TextButton(onClick = { deleting = null }, enabled = !busy) { Text("Batal") } }) }
}
