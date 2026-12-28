package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.DEFAULT_ACCOUNT_ID
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.contract.SubscriptionDraft
import com.aureus.moneytracking.domain.AmountExpression
import com.aureus.moneytracking.domain.CalendarDates
import com.aureus.moneytracking.domain.jsTrim
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val presets = listOf("7", "30", "365")

@Composable
internal fun SubscriptionEditor(
    state: ScreenState,
    actions: AppActions,
    original: Subscription?,
    close: () -> Unit,
) {
    val generation = rememberSaveable { state.ready.generation }
    val initialStart = rememberSaveable { (original?.startDate ?: state.today).toEpochDay() }
    var name by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(original?.icon) }
    var cost by rememberSaveable { mutableStateOf(original?.amount?.toString().orEmpty()) }
    var cycle by rememberSaveable { mutableStateOf((original?.cycleDays ?: 30).toString()) }
    var custom by rememberSaveable { mutableStateOf(cycle !in presets) }
    var manual by rememberSaveable { mutableStateOf(original?.manual ?: false) }
    var startText by rememberSaveable { mutableStateOf(dayText(LocalDate.ofEpochDay(initialStart))) }
    // Reconciliation can advance an untouched checkpoint while this sheet is open.
    var chosenDue by rememberSaveable { mutableStateOf<String?>(null) }
    var accountId by rememberSaveable { mutableStateOf(original?.accountId ?: DEFAULT_ACCOUNT_ID) }
    var firstPayment by rememberSaveable { mutableStateOf(true) }
    var addingAccount by rememberSaveable { mutableStateOf(false) }
    var pickingAccount by rememberSaveable { mutableStateOf(false) }
    var pickingIcon by rememberSaveable { mutableStateOf(false) }
    val start = parseDay(startText)
    val days = cycle.toIntOrNull()?.takeIf { it in 1..36_600 && cycle.all(Char::isDigit) }
    val amount = subscriptionAmount(cost)
    val future = start != null && start > state.today
    val afterStart = if (start != null && days != null) CalendarDates.plus(start, days.toLong()) else null
    val dueText = original?.let { chosenDue ?: dayText(it.nextPaymentDate) }
    val due = when {
        dueText != null -> parseDay(dueText)
        future -> start
        else -> afterStart
    }
    val account = state.snapshot.accounts.firstOrNull { it.id == accountId }
    val validName = name.jsTrim().length in 1..100
    val paused = original?.paused == true
    val overdue = !paused && !manual && due != null && due <= state.today
    val dateError = when {
        start == null || days == null -> null
        afterStart == null -> "Pilih tanggal mulai yang lebih awal atau siklus yang lebih pendek."
        due == null -> "Pilih tanggal tagihan yang valid."
        due < start -> "Tagihan berikutnya tidak boleh sebelum tanggal mulai."
        overdue && ChronoUnit.DAYS.between(due, state.today) / days >= 1000 ->
            "Terlalu banyak tagihan lampau. Pilih tanggal yang lebih baru."
        else -> null
    }
    val valid = validName && amount != null && days != null && start != null && due != null && dateError == null && account != null
    val dirty = name != original?.name.orEmpty() || cost != original?.amount?.toString().orEmpty() ||
        cycle != (original?.cycleDays ?: 30).toString() || start?.toEpochDay() != initialStart ||
        chosenDue != null || accountId != (original?.accountId ?: DEFAULT_ACCOUNT_ID) || !firstPayment ||
        icon != original?.icon || manual != (original?.manual ?: false)
    val enabled = !state.busy && generation == state.ready.generation
    val showFirst = original == null && !future && amount != 0L
    val tap = rememberTapSound()
    EditorSheet(
        title = if (original == null) "Tambah langganan" else "Ubah langganan",
        busy = state.busy, dirty = dirty, valid = enabled && valid, close = close,
        save = save@{
            val price = subscriptionAmount(cost) ?: return@save
            if (!enabled || !valid) return@save
            if (original == null) {
                val draft = SubscriptionDraft(name, price, start, days, accountId,
                    createTransactionNow = showFirst && firstPayment && price > 0, manual = manual, icon = icon)
                actions.write("Langganan ditambahkan", onCommitted = close) { addSubscription(draft, generation) }
            } else {
                val edited = original.copy(
                    name = name, amount = price, startDate = start, nextPaymentDate = due,
                    cycleDays = days, accountId = accountId, manual = manual, icon = icon,
                )
                actions.write("Langganan diperbarui", onCommitted = close) { updateSubscription(edited, generation) }
            }
        },
    ) {
        val focus = LocalFocusManager.current
        val night = isNight
        val colors = MaterialTheme.colorScheme
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.dimWhenDisabled(enabled)
                .motionClick(enabled, tapSound = true) { focus.clearFocus(); pickingIcon = true }) {
                ServiceBadge(name, icon, 50.dp, original.tone())
                Icon(Icons.Outlined.Edit, "Pilih ikon layanan", Modifier.align(Alignment.BottomEnd).size(20.dp)
                    .background(if (night) colors.primary else colors.onSurface, CircleShape).padding(4.dp),
                    tint = if (night) colors.onPrimary else Color.White)
            }
            OutlinedTextField(
                name, { name = it }, Modifier.weight(1f), enabled = enabled,
                label = { Text("Nama layanan") }, minLines = 1, maxLines = 4,
                shape = RoundedCornerShape(14.dp), isError = name.isNotEmpty() && !validName,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            )
        }
        if (name.isNotEmpty() && !validName) InlineError("Isi nama layanan, maksimal 100 karakter.")
        RollingNumberField(
            cost, { cost = it }, Modifier.fillMaxWidth(), enabled = enabled, prefix = { Text("Rp") },
            label = { Text("Biaya per tagihan") }, placeholder = { Text("0 jika gratis") },
            shape = RoundedCornerShape(14.dp), singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = SubscriptionHeadingFont,
                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
            isError = cost.isNotEmpty() && amount == null,
            supportingText = {
                RollingText(when {
                    cost.isEmpty() -> "Isi 0 untuk layanan gratis."
                    amount == null -> "Masukkan biaya dalam rupiah bulat, maksimal 15 digit."
                    else -> "${rupiah(amount)} per siklus"
                })
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        SectionLabel("Ulangi setiap")
        Column(Modifier.fillMaxWidth().resizePanel(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (preset in presets) Choice("$preset hari", !custom && cycle == preset, enabled) {
                    focus.clearFocus(); custom = false; cycle = preset
                }
                Choice("Lainnya", custom, enabled) { custom = true }
            }
            if (custom) RollingNumberField(
                cycle, { cycle = it }, Modifier.fillMaxWidth().revealPanel(Unit), enabled = enabled,
                label = { Text("Jumlah hari") }, singleLine = true, isError = days == null,
                supportingText = { RollingText(if (days == null) "Isi 1 sampai 36.600 hari." else "Berulang setiap ${groupDigits(days.toString())} hari.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        Column(Modifier.fillMaxWidth().background(if (night) colors.surfaceContainer else Color(0xFFF1F6FA), RoundedCornerShape(17.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp).resizePanel()) {
            DayField(if (original == null) "Tagihan pertama" else "Tanggal mulai", startText, state.today, enabled) { startText = it }
            if (original != null && dueText != null) {
                DayField("Tagihan berikutnya", dueText, original.nextPaymentDate, enabled) { chosenDue = it }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).dimWhenDisabled(enabled)
                .motionClick(enabled, tapSound = true) {
                    focus.clearFocus(); pickingAccount = true
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AwanArt("account-wallet", Modifier.size(24.dp))
                Text("Akun pembayaran", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(account?.name ?: "Pilih akun", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
                Icon(Icons.Outlined.ChevronRight, null)
            }
            if (showFirst) {
                PreferenceSwitch(
                    "Catat pembayaran pertama", firstPayment, enabled,
                    modifier = Modifier.revealPanel(Unit), labelStyle = MaterialTheme.typography.bodyMedium,
                ) { firstPayment = it }
            }
        }
        if (account == null) InlineError("Akun ini sudah dihapus. Pilih akun lain.")
        SectionLabel("Perpanjangan")
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice("Otomatis", !manual, enabled, false) { manual = false }
            Choice("Manual", manual, enabled, true) { manual = true }
        }
        if (dateError != null) InlineError(dateError)
        else {
            if (showFirst && firstPayment && amount != null && start != null && account != null) {
                Note("Pembayaran pertama: ${rupiah(amount)} dari ${account.name} pada ${dateLabel(start)}.")
            }
            if (original != null) Note("Mengubah siklus tidak menggeser tagihan berikutnya. Transaksi lama tetap sama.")
            Note(when {
                paused -> "Pencatatan dijeda."
                manual -> "Konfirmasi setiap pembayaran di kartu tagihan."
                amount == 0L -> "Jadwal tetap berulang untuk langganan gratis."
                overdue -> "Aureus juga akan mencatat semua tagihan yang terlewat sampai hari ini."
                due != null -> "Tagihan berikutnya akan dicatat otomatis pada ${dateLabel(due)}."
                else -> "Tagihan akan dicatat otomatis saat jatuh tempo."
            })
        }
    }
    if (pickingIcon) AureusSheet("Ikon layanan", onDismiss = { pickingIcon = false }, footer = {
        val source = remember { MutableInteractionSource() }
        OutlinedButton(onClick = { tap(); icon = null; pickingIcon = false }, interactionSource = source,
            modifier = Modifier.fillMaxWidth().pressMotion(source)) { Text("Gunakan inisial") }
    }) {
        ArtChooser(icon) { icon = it; pickingIcon = false }
    }
    if (addingAccount) com.aureus.moneytracking.ui.accounts.AccountForm(
        state, actions, null, onDismiss = { addingAccount = false }, onCreated = { accountId = it },
    )
    if (pickingAccount) AureusSheet("Akun pembayaran", onDismiss = { pickingAccount = false }) {
        MotionTextButton(tapSound = true, onClick = { pickingAccount = false; addingAccount = true }) { Text("Tambah akun") }
        Column(Modifier.selectableGroup()) {
            state.snapshot.accounts.forEach { item ->
                val selected = accountId == item.id
                val source = remember { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source, enabled)
                    .selectable(selected, source, LocalIndication.current, enabled, Role.RadioButton) {
                    tap(); accountId = item.id; pickingAccount = false
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected, onClick = null, enabled = enabled)
                    Text(item.name, Modifier.dimWhenDisabled(enabled))
                }
            }
        }
    }
}

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, enabled: Boolean, manual: Boolean? = null, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val night = isNight
    val shape = RoundedCornerShape(14.dp)
    val fill = when (manual) {
        true -> if (night) Mist.expense.fill else Color(0xFFFFE7D8)
        false -> if (night) Mist.income.fill else Color(0xFFD9F5E8)
        null -> if (night) colors.primaryContainer else Color(0xFFD4EBFF)
    }
    val edge = when (manual) {
        true -> if (night) Mist.expense.label else Color(0xFFE8915C)
        false -> if (night) Mist.income.label else Color(0xFF54B590)
        null -> if (night) Mist.selectionBorder else Color(0xFF4D95CE)
    }
    val text = if (night) edge else when (manual) {
        true -> Color(0xFF823E1B)
        false -> Color(0xFF154C3C)
        null -> Color(0xFF144D7D)
    }
    val source = remember { MutableInteractionSource() }
    val tap = rememberTapSound()
    Row(Modifier.weight(1f).pressMotion(source, enabled).dimWhenDisabled(enabled).clip(shape)
        .background(selectionColor(if (selected) fill else colors.surfaceVariant))
        .border(1.5.dp, selectionColor(if (selected) edge else edge.copy(alpha = 0f)), shape)
        .selectable(selected, source, LocalIndication.current, enabled, Role.RadioButton) {
            if (!selected) tap()
            select()
        }.heightIn(min = 48.dp).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        if (manual != null) AwanArt(modeArt(manual), Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.titleSmall,
            color = selectionColor(if (selected) text else colors.onSurface), textAlign = TextAlign.Center)
    }
}

internal fun subscriptionAmount(raw: String): Long? =
    raw.takeIf { it.all { digit -> digit in '0'..'9' } }?.let { AmountExpression.evaluate(it, allowZero = true) }
