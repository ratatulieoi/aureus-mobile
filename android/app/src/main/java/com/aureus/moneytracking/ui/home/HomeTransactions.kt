package com.aureus.moneytracking.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun RecentHeading(today: LocalDate, data: HomeData, hidden: Boolean, history: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(top = 9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Transaksi terbaru", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
                fontSize = 20.5.sp, letterSpacing = (-.043).em)
            Row(Modifier.motionClick(onClick = history).heightIn(min = 44.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text("Lihat semua", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = colors.primary)
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(17.dp), tint = colors.primary)
            }
        }
        if (data.todayRows.isEmpty()) {
            Text("Belum ada transaksi hari ini.", Modifier.fillMaxWidth().padding(vertical = 32.dp),
                textAlign = TextAlign.Center, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("Hari ini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(today.format(ShortDate), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                RollingText(if (hidden) "••••••" else rupiah(data.dayNet, signed = true), Modifier.weight(1f),
                    textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

private fun Transaction.accountNames(snapshot: LedgerSnapshot): String {
    fun account(id: String?) = snapshot.accounts.firstOrNull { it.id == id }?.name ?: "Akun tidak tersedia"
    return if (type == TRANSFER) "${account(accountId)} → ${account(toAccountId)}" else account(accountId)
}

private fun Transaction.price(hidden: Boolean) = if (hidden) "••••••" else rupiah(if (type == EXPENSE) -amount else amount, signed = type == INCOME)

@Composable
internal fun HomeRecent(snapshot: LedgerSnapshot, row: Transaction, hidden: Boolean, first: Boolean, last: Boolean, open: () -> Unit) {
    val top = if (first) 21.dp else 0.dp
    val bottom = if (last) 21.dp else 0.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter).background(HomePaper, RoundedCornerShape(top, top, bottom, bottom))
        .padding(horizontal = 14.dp).padding(top = if (first) 4.dp else 0.dp, bottom = if (last) 4.dp else 0.dp)) {
        if (!first) HorizontalDivider()
        Row(Modifier.fillMaxWidth().motionClick(onClick = open).heightIn(min = 66.dp).padding(vertical = 7.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            ArtBadge(categoryArt(snapshot, row.categoryKey, row.type), Modifier.size(41.dp))
            val name = row.description
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(if (row.type == TRANSFER || name == row.category) row.accountNames(snapshot) else row.categoryKey.categoryLabel,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val price = row.price(hidden)
            Column(Modifier.widthIn(max = 132.dp), horizontalAlignment = Alignment.End) {
                RollingText(price, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.End, fontWeight = FontWeight.ExtraBold,
                    color = if (row.type == INCOME) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    fontSize = if (price.length > 14) 13.sp else 15.sp, lineHeight = 1.25.em)
                if (!hidden && row.fee > 0) RollingText("Biaya ${rupiah(row.fee)}", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
internal fun TransactionDetails(state: ScreenState, actions: AppActions, row: Transaction, hidden: Boolean = false, dismiss: () -> Unit) {
    val tap = rememberTapSound()
    var deleting by rememberSaveable(row.id) { mutableStateOf(false) }
    val pin = row.category?.let { category ->
        state.snapshot.templates.find { template ->
            template == TransactionTemplate(template.id, row.type, row.amount, category, row.description, row.accountId, row.toAccountId, row.fee)
        }
    }
    val date = row.date.atZone(state.zone)
    AureusSheet("Detail transaksi", onDismiss = dismiss) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            ArtBadge(categoryArt(state.snapshot, row.categoryKey, row.type), Modifier.size(56.dp))
            Text(row.description, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            RollingText(row.price(hidden), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text("${row.categoryKey.categoryLabel} · ${dateLabel(date.toLocalDate())} · ${date.format(DateTimeFormatter.ofPattern("HH.mm"))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Text(row.accountNames(state.snapshot), textAlign = TextAlign.Center)
            if (!hidden && row.fee > 0) RollingText("Biaya ${rupiah(row.fee)}", style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth()) {
            DetailAction("Ubah", R.drawable.glyph_edit, !state.busy) { dismiss(); actions.entry(EntryRequest.Edit(row.id)) }
            if (row.category != null) DetailAction(if (pin == null) "Favorit" else "Lepas", if (pin == null) R.drawable.glyph_star else R.drawable.glyph_starred, !state.busy) {
                if (pin == null) actions.write("Ditambahkan ke favorit", dismiss) { pinTransaction(row.id, it) }
                else actions.write("Favorit dilepas", dismiss) { deleteTemplate(pin.id, it) }
            }
            DetailAction("Hapus", R.drawable.glyph_trash, !state.busy) { tap(); deleting = true }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false }, title = { Text("Hapus transaksi?") },
        text = { Text(if (hidden) row.description else "${row.description} · ${rupiah(row.amount)}") },
        dismissButton = { MotionTextButton(onClick = { tap(); deleting = false }) { Text("Batal") } },
        confirmButton = {
            MotionTextButton(enabled = !state.busy, onClick = {
                deleting = false
                actions.write("Transaksi dihapus", dismiss) { deleteTransaction(row.id, it) }
            }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
private fun RowScope.DetailAction(label: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    val description = when (label) {
        "Favorit" -> "Tambahkan ke favorit"
        "Lepas" -> "Lepas dari favorit"
        "Ubah" -> "Ubah atau hapus"
        else -> label
    }
    Column(Modifier.weight(1f).semantics { contentDescription = description }
        .motionClick(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), null, Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).padding(11.dp),
            tint = when {
                icon == R.drawable.glyph_trash -> MaterialTheme.colorScheme.error
                isNight && icon != R.drawable.glyph_starred -> MaterialTheme.colorScheme.onSurface
                else -> Color.Unspecified
            })
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
