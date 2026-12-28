package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

internal data class PaymentDate(val day: LocalDate, val recordedOn: LocalDate?)

private val renewalId = Regex("renewal_(.+)_[0-9]{4}-[0-9]{2}-[0-9]{2}")
internal val byDueDate = compareBy<Subscription>({ it.paused }, { it.nextPaymentDate })

internal fun Subscription.expired(today: LocalDate) = manual && !paused && nextPaymentDate < today

@Composable
fun SubscriptionsScreen(state: ScreenState, actions: AppActions, bottomPadding: Dp) = key(state.ready.generation) {
    val snapshot = state.snapshot
    val items = remember(snapshot.subscriptions, snapshot.manualOrder) {
        if (snapshot.manualOrder) snapshot.subscriptions else snapshot.subscriptions.sortedWith(byDueDate)
    }
    val active = remember(items, state.today) { items.filterNot { it.paused || it.expired(state.today) } }
    val accounts = remember(snapshot.accounts) { snapshot.accounts.associate { it.id to it.name } }
    val payments = remember(snapshot.transactions, state.today, state.zone) {
        val last = mutableMapOf<String, PaymentDate>()
        for (row in snapshot.transactions) {
            if (row.type != TransactionType.EXPENSE || row.category != "Langganan") continue
            val id = row.subscriptionId ?: renewalId.matchEntire(row.id)?.groupValues?.get(1) ?: continue
            // A backdated payment belongs on its transaction date, not the day it was entered.
            val date = row.date.atZone(state.zone).toLocalDate()
            if (date <= state.today && date > (last[id]?.day ?: LocalDate.MIN)) last[id] = PaymentDate(date, row.recordedOn)
        }
        last
    }
    val list = rememberLazyListState()
    val motion = motionEnabled()
    var revealTarget by remember { mutableStateOf<String?>(null) }
    var month by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDay by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    fun collapse() {
        expanded = null
        selectedDay = null
        revealTarget = null
    }
    fun reveal(item: Subscription, day: LocalDate) {
        if (expanded == item.id && selectedDay == day) return collapse()
        expanded = item.id
        selectedDay = day
        month = YearMonth.from(day)
        revealTarget = item.id
    }
    var beforeEdit by remember { mutableStateOf<List<Subscription>?>(null) }
    LaunchedEffect(items, editing, adding) {
        val before = beforeEdit ?: return@LaunchedEffect
        if (adding || editing != null) return@LaunchedEffect
        beforeEdit = null
        if (items == before) return@LaunchedEffect
        val previous = before.associateBy { it.id }
        val updated = items.firstOrNull { it.id !in previous }
            ?: items.firstOrNull { it.id == expanded && it != previous[it.id] } ?: return@LaunchedEffect
        collapse()
        month = YearMonth.from(updated.nextPaymentDate)
        revealTarget = updated.id
    }
    // Restoring a tab restores its scroll position, not the last reveal request.
    LaunchedEffect(revealTarget) {
        val id = revealTarget ?: return@LaunchedEffect
        try {
            val index = items.indexOfFirst { it.id == id }
            if (index >= 0) list.revealSubscription(id, index + 1, motion)
        } finally {
            if (revealTarget == id) revealTarget = null
        }
    }
    val tap = rememberTapSound()
    val add = { beforeEdit = items; adding = true }
    var showReminder by rememberSaveable { mutableStateOf(false) }
    val night = isNight
    val background = if (night) MaterialTheme.colorScheme.background else Color(0xFFFFF3CE)
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().background(background).windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ),
        contentPadding = PaddingValues(start = PageGutter, top = 22.dp, end = PageGutter, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Langganan", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = SubscriptionHeadingFont,
                        fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-1.1).sp))
                val enabled = snapshot.notificationPreferences.enabled
                MotionIconButton(tapSound = true, onClick = { showReminder = true }, modifier = Modifier.size(44.dp).background(SubscriptionPaper, CircleShape).semantics {
                    stateDescription = if (enabled) "Aktif" else "Nonaktif"
                }) {
                    if (enabled) Icon(Icons.Filled.Notifications, null, tint = Color(0xFFFFCA49))
                    Icon(painterResource(R.drawable.glyph_bell), "Pengingat langganan")
                }
                MotionIconButton(tapSound = true, onClick = add, modifier = Modifier.size(44.dp).background(SubscriptionPaper, CircleShape)) {
                    Icon(Icons.Outlined.Add, "Tambah langganan")
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Note("Perkiraan per bulan")
                    MoneyText(remember(active) { monthlyEstimate(active) }, modifier = Modifier.padding(top = 5.dp),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = SubscriptionHeadingFont,
                            fontWeight = FontWeight.ExtraBold, lineHeight = 35.sp, letterSpacing = (-1.35).sp),
                        align = TextAlign.Start)
                }
                RollingText("${active.size} aktif", Modifier.rotate(-6f)
                    .border(1.5.dp, if (night) Mist.income.label else Color(0xFFBA6B30), RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp), color = if (night) Mist.income.label else Color(0xFF954416),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = SubscriptionHeadingFont,
                        fontSize = 14.sp, fontWeight = FontWeight.ExtraBold))
            }
            BillingCalendar(month ?: YearMonth.from(state.today), state.today, items, selectedDay,
                changeMonth = { month = it; collapse() },
                select = { day, due -> if (due.size == 1) reveal(due.single(), day) else picking = day },
            )
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Jadwal tagihan", Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = SubscriptionHeadingFont,
                        fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp))
                if (items.size > 1) MotionTextButton(tapSound = true, onClick = { ordering = true }, enabled = !state.busy) {
                    val tint = when {
                        !night -> Color(0xFF245477)
                        state.busy -> LocalContentColor.current
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Icon(Icons.Outlined.SwapVert, null, Modifier.size(17.dp), tint = tint)
                    Spacer(Modifier.width(6.dp))
                    Text("Urutkan", color = tint, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.blockedSubscriptionIds.isNotEmpty()) {
                InlineError("Ada perpanjangan yang belum tercatat. Periksa tanggal pada layanan yang ditandai.")
            }
            if (items.isEmpty()) {
                Note("Catat paket internet, musik, atau layanan lain.", Modifier.padding(bottom = 12.dp))
                val source = remember { MutableInteractionSource() }
                Button(onClick = { tap(); add() }, interactionSource = source,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source),
                    shape = RoundedCornerShape(16.dp), colors = subscriptionButtonColors()) {
                    Text("Tambah langganan")
                }
            }
        }
        items(items, key = { it.id }) { item ->
            val open = expanded == item.id
            SubscriptionCard(item, accounts.getValue(item.accountId), payments[item.id], state, actions,
                selected = if (open) selectedDay else null,
                toggle = { if (open) collapse() else reveal(item, item.nextPaymentDate) },
                edit = { beforeEdit = items; editing = item.id },
                changed = { next -> collapse(); if (next != null) month = YearMonth.from(next) },
            )
        }
    }
    if (showReminder) {
        AureusSheet("Pengingat langganan", onDismiss = { showReminder = false }) {
            DeliveryControl(state, actions)
        }
    }
    picking?.let { day ->
        AureusSheet(dateLabel(day), onDismiss = { picking = null }) {
            items.filter { it.dueOn(day) }.forEach { item ->
                LedgerRow(item.name, art = item.icon, onClick = { tap(); picking = null; reveal(item, day) }) {
                    if (item.paused) Note("Dijeda") else MoneyText(item.amount)
                }
            }
        }
    }
    val selected = items.find { it.id == editing }
    if (adding || selected != null) {
        SubscriptionEditor(state, actions, selected, close = { adding = false; editing = null })
    }
    if (ordering) SubscriptionOrder(items, state.today, state.busy, close = { ordering = false }) { ids, manual ->
        actions.write("Urutan langganan disimpan", onCommitted = { ordering = false }) { generation ->
            setSubscriptionOrder(ids, manual, generation)
        }
    }
}

// Combine exact daily rates first. Rounding each subscription separately loses rupiah.
internal fun monthlyEstimate(items: List<Subscription>): BigInteger {
    var numerator = BigInteger.ZERO
    var denominator = BigInteger.ONE
    for (item in items) {
        val cycle = item.cycleDays.toBigInteger()
        val factor = cycle / denominator.gcd(cycle)
        denominator *= factor
        numerator = numerator * factor + item.amount.toBigInteger() * (denominator / cycle)
    }
    return (numerator * 30.toBigInteger() + denominator.shiftRight(1)) / denominator
}
