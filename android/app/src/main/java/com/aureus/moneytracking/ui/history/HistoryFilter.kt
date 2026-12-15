package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.home.HomeChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val HistoryQuery.selectedCategories: Set<String>
    get() = category?.let { categories + it } ?: categories

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryFilter(
    state: ScreenState, data: HistoryView?, onDismiss: () -> Unit, onApply: (HistoryQuery) -> Unit,
) {
    val query = state.history
    val snapshot = state.snapshot
    var type by rememberSaveable { mutableStateOf(query.type) }
    var account by rememberSaveable { mutableStateOf(query.accountId) }
    var picked by rememberSaveable { mutableStateOf(query.selectedCategories.toList()) }
    var search by rememberSaveable { mutableStateOf("") }
    val draft = query.copy(type = type, accountId = account, category = null, categories = picked.toSet())
    val names = remember(snapshot, data, query) {
        val choices = if (query.type == null && data != null) data.categories else categoryChoices(snapshot, null)
        (choices + query.selectedCategories).distinct()
    }
    val count = remember(snapshot, draft, state.zone) { mutableStateOf<Int?>(null) }
    LaunchedEffect(count) {
        count.value = withContext(Dispatchers.Default) { LedgerQueries.history(snapshot, draft, state.zone).size }
    }
    AureusSheet("Filter transaksi", onDismiss, footer = {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            TextButton(onClick = { type = null; account = null; picked = emptyList(); search = "" }) { Text("Atur ulang") }
            val label = when (val result = count.value) {
                null -> "Terapkan"
                0 -> "Terapkan · 0 hasil"
                else -> "Lihat $result transaksi"
            }
            PrimaryButton(label, { onApply(draft) }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }) {
        SectionLabel("Jenis")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeChoice("Semua", type == null) { type = null }
            for (kind in TransactionType.entries) {
                HomeChoice(when (kind) { INCOME -> "Masuk"; EXPENSE -> "Keluar"; TRANSFER -> "Transfer" }, type == kind) { type = kind }
            }
        }
        SectionLabel("Akun")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HomeChoice("Semua", account == null) { account = null }
            for (item in snapshot.accounts) HomeChoice(item.name, account == item.id) { account = item.id }
        }
        SectionLabel("Kategori")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (picked.isEmpty()) "Bisa pilih lebih dari satu" else "${picked.size} dipilih",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (picked.isNotEmpty()) TextButton(onClick = { picked = emptyList() }) { Text("Hapus pilihan") }
        }
        if (names.size > 12) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("Cari kategori") }, singleLine = true, shape = MaterialTheme.shapes.medium)
        val matches = names.filter { it.contains(search.trim(), ignoreCase = true) }
        if (matches.isEmpty()) Text("Tidak ada kategori yang cocok.")
        val colors = MaterialTheme.colorScheme
        for (line in matches.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                for (name in line) {
                    val active = name in picked
                    val kind = if (name in snapshot.categories.income && name !in snapshot.categories.expense) INCOME else EXPENSE
                    val shape = MaterialTheme.shapes.medium
                    Box(Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .background(if (active) colors.secondaryContainer else colors.surface)
                        .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, shape)
                        .toggleable(active, role = Role.Checkbox) { picked = if (it) picked + name else picked - name }) {
                        Row(Modifier.heightIn(min = 54.dp).padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            AwanArt(categoryArt(snapshot, name, kind), Modifier.size(32.dp))
                            Text(name, style = MaterialTheme.typography.labelMedium)
                        }
                        if (active) Icon(Icons.Outlined.Check, null, Modifier.align(Alignment.TopEnd)
                            .background(colors.primary, CircleShape).size(18.dp).padding(2.dp), tint = colors.onPrimary)
                    }
                }
                if (line.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
