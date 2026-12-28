package com.aureus.moneytracking.ui.history

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.categoryLabel
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun HistoryChoice(label: String, active: Boolean, onClick: () -> Unit) {
    val tap = rememberTapSound()
    val source = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val selectedFill = if (isNight) colors.primary else colors.onSurface
    val selectedText = if (isNight) colors.onPrimary else colors.surface
    val fill by animateColorAsState(if (active) selectedFill else colors.surfaceVariant, tween(165), label = "Pilihan")
    val text by animateColorAsState(if (active) selectedText else colors.onSurface, tween(165), label = "Label")
    Box(Modifier.pressMotion(source).clip(RoundedCornerShape(14.dp)).background(fill)
        .selectable(active, source, LocalIndication.current, role = Role.RadioButton) { tap(); onClick() }
        .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = text)
    }
}

internal val HistoryQuery.selectedCategories: Set<String>
    get() = category?.let { categories + it } ?: categories

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryFilter(
    state: ScreenState, data: HistoryView?, onDismiss: () -> Unit, onApply: (HistoryQuery) -> Unit,
) {
    val tap = rememberTapSound()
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
        count.value = withContext(Dispatchers.Default) { historyRows(snapshot, draft, state.zone).size }
    }
    AureusSheet("Filter transaksi", onDismiss, footer = {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            MotionTextButton(tapSound = true, onClick = { type = null; account = null; picked = emptyList(); search = "" }) { Text("Atur ulang") }
            val label = when (val result = count.value) {
                null -> "Terapkan"
                0 -> "Terapkan · 0 hasil"
                else -> "Lihat $result transaksi"
            }
            PrimaryButton(label, { tap(); onApply(draft) }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }) {
        SectionLabel("Jenis")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HistoryChoice("Semua", type == null) { type = null }
            for (kind in TransactionType.entries) {
                HistoryChoice(when (kind) { INCOME -> "Masuk"; EXPENSE -> "Keluar"; TRANSFER -> "Transfer" }, type == kind) { type = kind }
            }
        }
        SectionLabel("Akun")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HistoryChoice("Semua", account == null) { account = null }
            for (item in snapshot.accounts) HistoryChoice(item.name, account == item.id) { account = item.id }
        }
        SectionLabel("Kategori")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RollingText(if (picked.isEmpty()) "Bisa pilih lebih dari satu" else "${picked.size} dipilih",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (picked.isNotEmpty()) MotionTextButton(tapSound = true, onClick = { picked = emptyList() }) { Text("Hapus pilihan") }
        }
        if (names.size > 12) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("Cari kategori") }, singleLine = true, shape = MaterialTheme.shapes.medium)
        val matches = names.filter { it.categoryLabel.contains(search.trim(), ignoreCase = true) }
        if (matches.isEmpty()) Text("Tidak ada kategori yang cocok.")
        val colors = MaterialTheme.colorScheme
        val night = isNight
        val selectedFill = if (night) Mist.selection else Color(0xFFDEEFFF)
        val selectedBorder = if (night) Mist.selectionBorder else Color(0xFF236CA5)
        val moving = motionEnabled()
        val columns = if (LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenWidthDp < 340) 1 else 2
        for (line in matches.chunked(columns)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                for (name in line) key(name) {
                    val active = name in picked
                    val kind = if (name in snapshot.categories.income && name !in snapshot.categories.expense) INCOME else EXPENSE
                    val art = categoryArt(snapshot, name, kind)
                    val tone = categoryTone(art)
                    val idleFill = if (night) tone.night else colors.surface
                    val idleBorder = if (night) tone.edge else Color(0xFFD8E1E5)
                    val shape = MaterialTheme.shapes.medium
                    val source = remember { MutableInteractionSource() }
                    val fill = animateColorAsState(if (active) selectedFill else idleFill, tween(if (moving) 170 else 0), label = "Kategori")
                    Box(Modifier.weight(1f).fillMaxHeight().pressMotion(source).clip(shape)
                        .drawBehind { drawRect(fill.value) }
                        .border(if (active) 2.dp else 1.dp, if (active) selectedBorder else idleBorder, shape)
                        .toggleable(active, source, LocalIndication.current, role = Role.Checkbox) {
                            tap()
                            picked = if (it) picked + name else picked - name
                        }) {
                        Row(Modifier.heightIn(min = 54.dp).padding(start = 8.dp, end = 22.dp, top = 8.dp, bottom = 8.dp),
                            Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            AwanArt(art, Modifier.size(32.dp))
                            Text(if (name == "Transfer") "Kategori transfer" else name.categoryLabel, style = MaterialTheme.typography.labelMedium)
                        }
                        AnimatedCheck(active, selectedBorder, Modifier.align(Alignment.TopEnd).padding(3.dp).size(18.dp),
                            mark = colors.onPrimary)
                    }
                }
                if (line.size < columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}
