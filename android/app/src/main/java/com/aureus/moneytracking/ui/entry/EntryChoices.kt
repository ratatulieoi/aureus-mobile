package com.aureus.moneytracking.ui.entry

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.subscriptions.CalendarSheet
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.accounts.AccountForm
import androidx.compose.foundation.rememberScrollState
import java.time.LocalDate

internal enum class Picker { Category, Source, Destination, Date, Delete }

internal val TransactionType.label: String
    get() = when (this) {
        TransactionType.EXPENSE -> "Pengeluaran"
        TransactionType.INCOME -> "Pemasukan"
        TransactionType.TRANSFER -> TRANSFER_CATEGORY
    }

@Composable
private fun Modifier.choice(active: Boolean, enabled: Boolean, fill: Color? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed = pressMotion(source, enabled)
    return (if (fill == null) pressed else pressed.background(selectionColor(fill)))
        .selectable(active, source, LocalIndication.current, enabled, Role.RadioButton, onClick)
}

@Composable
internal fun TypeSelector(selected: TransactionType, enabled: Boolean, onSelect: (TransactionType) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)
    val option: @Composable (TransactionType, Modifier) -> Unit = { type, modifier ->
        val active = type == selected
        val tint = when (type) {
            TransactionType.EXPENSE -> Color(0xFFFFE1CE) to Color(0xFF91310E)
            TransactionType.INCOME -> Color(0xFFC6EFDC) to Color(0xFF075A42)
            TransactionType.TRANSFER -> Color(0xFFD9ECFF) to Color(0xFF174878)
        }
        Box(
            modifier.magneticPill(active, tint.first)
                .clip(RoundedCornerShape(32.dp))
                .choice(active, enabled) { onSelect(type) }
                .heightIn(min = 48.dp).padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(type.label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = selectionColor(if (active) tint.second else colors.onSurfaceVariant))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val scale = LocalDensity.current.fontScale
        if (scale > 1.25f || maxWidth < 264.dp * scale) {
            Column { types.forEach { option(it, Modifier.fillMaxWidth()) } }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            types.forEach { option(it, Modifier.weight(if (it == TransactionType.TRANSFER) 0.86f else 1.1f)) }
        }
    }
}

@Composable
internal fun EntryDetails(
    state: ScreenState,
    form: EntryForm,
    original: Transaction?,
    onCategory: (String) -> Unit,
    onSwap: () -> Unit,
    editingFee: Boolean,
    onFee: () -> Unit,
    onClearFee: () -> Unit,
    onPick: (Picker) -> Unit,
) {
    val accounts = state.snapshot.accounts
    val source = accounts.find { it.id == form.accountId }
    val destination = accounts.find { it.id == form.toAccountId }
    val categories = Categories.list(state.snapshot.categories, form.type)
    val available = form.category in categories
    val retained = original?.type == form.type && original.category == form.category
    val date = when (form.date) {
        state.today -> "Hari ini"
        state.today.minusDays(1) -> "Kemarin"
        else -> dateLabel(form.date)
    }
    if (form.transfer) {
        TransferAccounts(
            source = source?.name ?: "Pilih akun",
            destination = destination?.name ?: if (accounts.size < 2) "Tambah akun tujuan" else "Pilih tujuan",
            enabled = !state.busy, canSwap = destination != null && destination.id != form.accountId,
            onSwap = onSwap, onPick = onPick,
        )
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!form.transfer) {
            MotionTextButton(
                onClick = { onPick(Picker.Source) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                shape = RoundedCornerShape(15.dp),
                enabled = !state.busy, contentPadding = PaddingValues(4.dp),
            ) {
                AwanArt("account-wallet", Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Text(source?.name ?: "Pilih akun", Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.glyph_down), null, Modifier.size(14.dp))
            }
            Spacer(Modifier.width(6.dp))
        }
        if (form.transfer) {
            Box(Modifier.weight(1f)) {
                AmountLine(form.fee, fee = true, active = editingFee, enabled = !state.busy,
                    onSelect = onFee, onClear = onClearFee)
            }
            Spacer(Modifier.width(6.dp))
        }
        MotionTextButton(
            colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
            shape = RoundedCornerShape(15.dp),
            onClick = { onPick(Picker.Date) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            enabled = !state.busy, contentPadding = PaddingValues(4.dp),
        ) {
            Icon(painterResource(R.drawable.glyph_calendar), "Tanggal transaksi", Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(date, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.size(14.dp))
        }
    }
    if (form.transfer) Text("Biaya dipotong dari akun asal.", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!form.transfer) {
        val names = listOfNotNull(form.category.takeIf { retained && !available }) + categories
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f).revealPanel()) {
                val tileWidth = if (LocalConfiguration.current.screenWidthDp <= 359) (maxWidth - 7.dp) / 2.4f else (maxWidth - 12.dp) / 3
                val stripScroll = rememberScrollState()
                val offset = (tileWidth + 6.dp) * names.indexOf(form.category).coerceAtLeast(0) - (maxWidth - tileWidth) / 2
                val selectedOffset = with(LocalDensity.current) { offset.roundToPx() }
                LaunchedEffect(form.category, tileWidth) { stripScroll.scrollTo(selectedOffset.coerceAtLeast(0)) }
                Row(Modifier.horizontalScroll(stripScroll).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEach { name ->
                        val active = name == form.category
                        val shape = RoundedCornerShape(15.dp)
                        Column(Modifier.width(tileWidth).clip(shape)
                            .choice(active, !state.busy, if (active) Color(0xFFDBEDFF) else MaterialTheme.colorScheme.surfaceVariant) { onCategory(name) }
                            .border(2.dp, selectionColor(if (active) Color(0xFF256CA6) else Color(0x00256CA6)), shape)
                            .semantics { contentDescription = name }
                            .heightIn(min = 72.dp)
                            .padding(horizontal = 4.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            AwanArt(categoryArt(state.snapshot, name, form.type), Modifier.size(30.dp))
                            Text(if (name == "Makanan & Minuman") "Makanan" else name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            val all = remember { MutableInteractionSource() }
            Surface(onClick = { onPick(Picker.Category) }, enabled = !state.busy,
                modifier = Modifier.pressMotion(all, !state.busy), interactionSource = all,
                shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.width(56.dp).heightIn(min = 72.dp).padding(4.dp).semantics { contentDescription = "Semua kategori" }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (names.isEmpty()) Icon(painterResource(R.drawable.glyph_plus), null, Modifier.size(30.dp))
                    else Icon(painterResource(R.drawable.glyph_more), null, Modifier.size(30.dp))
                    Text(if (names.isEmpty()) "Tambah" else "Semua", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (original != null && original.category == null && form.category.isEmpty()) {
            Text("Pilih kategori untuk transaksi ini.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (!available && !retained && form.category.isNotBlank()) InlineError("Pilih kategori yang masih tersedia.")
    }
    if (form.date > state.today) {
        Text(
            if (original?.date?.atZone(state.zone)?.toLocalDate() == form.date) "Tanggal asli dari impor."
            else "Pilih hari ini atau tanggal sebelumnya.", style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun TransferAccounts(
    source: String,
    destination: String,
    enabled: Boolean,
    canSwap: Boolean,
    onSwap: () -> Unit,
    onPick: (Picker) -> Unit,
) {
    val stack = LocalDensity.current.fontScale > 1.3f || LocalConfiguration.current.screenWidthDp < 340
    var reversed by remember { mutableStateOf(false) }
    val target = if (reversed) 1f else 0f
    val turn = if (motionEnabled()) animateFloatAsState(target, tween(280), label = "Tukar akun") else null
    val remaining = { if (turn == null) 0f else kotlin.math.abs(target - turn.value) }
    val swap = {
        if (turn != null) reversed = !reversed
        onSwap()
    }
    val arrow: @Composable () -> Unit = {
        AwanArt("transfer", Modifier.size(24.dp).graphicsLayer {
            rotationZ = (turn?.value ?: target) * 180f + (if (stack) 90f else 0f)
            alpha = if (enabled && canSwap) 1f else .38f
        })
    }
    val account: @Composable (Picker, Modifier) -> Unit = { picker, modifier ->
        val from = picker == Picker.Source
        MotionTextButton(onClick = { onPick(picker) }, modifier = modifier.heightIn(min = 48.dp), enabled = enabled,
            shape = RoundedCornerShape(15.dp), contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
            Icon(painterResource(R.drawable.awan_account_wallet), if (from) "Akun asal" else "Akun tujuan", Modifier.size(20.dp), Color.Unspecified)
            Spacer(Modifier.width(6.dp))
            AccountName(source, destination, from, stack, remaining, Modifier.weight(1f))
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.size(14.dp))
        }
    }
    if (stack) Column(Modifier.revealPanel(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        account(Picker.Source, Modifier.fillMaxWidth())
        MotionTextButton(onClick = swap, enabled = enabled && canSwap) {
            arrow()
            Spacer(Modifier.width(6.dp))
            Text("Tukar akun")
        }
        account(Picker.Destination, Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth().revealPanel(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        account(Picker.Source, Modifier.weight(1f))
        MotionIconButton(onClick = swap, enabled = enabled && canSwap,
            modifier = Modifier.semantics { contentDescription = "Tukar akun" }, content = arrow)
        account(Picker.Destination, Modifier.weight(1f))
    }
}

@Composable
internal fun ChoiceSheet(
    picker: Picker,
    state: ScreenState,
    actions: AppActions,
    form: EntryForm,
    original: Transaction?,
    onChange: (EntryForm) -> Unit,
    onManage: (Page) -> Unit,
    dismiss: () -> Unit,
) {
    val tap = rememberTapSound()
    val category = picker == Picker.Category
    val destination = picker == Picker.Destination
    var creating by rememberSaveable { mutableStateOf(destination && state.snapshot.accounts.size == 1) }
    fun applyAccount(id: String) {
        onChange(if (destination) form.copy(toAccountId = id)
        else form.copy(accountId = id, toAccountId = form.toAccountId?.takeUnless { it == id }))
    }
    if (creating) {
        AccountForm(state, actions, null, onDismiss = dismiss, onCreated = ::applyAccount)
        return
    }
    val title = when {
        category -> "Pilih kategori"
        destination -> "Akun tujuan"
        form.transfer -> "Akun asal"
        else -> "Pilih akun"
    }
    AureusSheet(
        title, onDismiss = dismiss,
        footer = {
            MotionTextButton(onClick = { onManage(if (category) Page.CATEGORIES else Page.ACCOUNTS) }) {
                Text(if (category) "Kelola kategori" else "Kelola akun")
            }
        },
    ) {
        if (category) {
            val names = Categories.list(state.snapshot.categories, form.type)
            val retained = original?.takeIf { it.type == form.type }?.category?.takeUnless { it in names }
            (listOfNotNull(retained) + names).forEach { name ->
                LedgerRow(if (name == retained) "$name (sebelumnya)" else name, art = categoryArt(state.snapshot, name, form.type),
                    onClick = if (state.busy) null else ({
                        if (name != form.category) tap()
                        onChange(form.copy(category = name))
                    })) {
                    if (name == form.category) Icon(Icons.Outlined.Check, "Dipilih")
                }
            }
        } else {
            MotionTextButton(onClick = { tap(); creating = true }) { Text("Tambah akun") }
            state.snapshot.accounts.filterNot { destination && it.id == form.accountId }.forEach { account ->
                val selected = account.id == (if (destination) form.toAccountId else form.accountId)
                LedgerRow(account.name, art = "account-wallet", onClick = {
                    if (!selected) tap()
                    applyAccount(account.id)
                }) {
                    if (selected) Icon(Icons.Outlined.Check, "Dipilih")
                }
            }
        }
    }
}

@Composable
internal fun DateSheet(form: EntryForm, today: LocalDate, onPick: (LocalDate) -> Unit, dismiss: () -> Unit) {
    CalendarSheet("Tanggal transaksi", minOf(form.date, today), today, false, onPick, dismiss)
}
