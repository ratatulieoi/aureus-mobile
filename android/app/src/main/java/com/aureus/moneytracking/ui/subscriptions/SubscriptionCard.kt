package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.domain.CalendarDates
import com.aureus.moneytracking.domain.INDONESIAN
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal fun modeArt(manual: Boolean) = if (manual) "svc-tap" else "svc-auto"

@Composable
internal fun ServiceBadge(name: String, icon: String?, size: Dp, tone: Color = Color(0xFFFFC582)) {
    if (icon != null) ArtBadge(icon, Modifier.size(size))
    else Box(Modifier.size(size).background(tone, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
        val initial = name.trim().let { if (it.isEmpty()) "+" else it.substring(0, Character.offsetByCodePoints(it, 0, 1)) }
        Text(initial.uppercase(INDONESIAN), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun SubscriptionCard(
    item: Subscription,
    account: String,
    paid: PaymentDate?,
    state: ScreenState,
    actions: AppActions,
    selected: LocalDate?,
    toggle: () -> Unit,
    edit: () -> Unit,
    reminders: () -> Unit,
    changed: (LocalDate?) -> Unit,
) {
    val open = selected != null
    val days = ChronoUnit.DAYS.between(state.today, item.nextPaymentDate)
    val expired = item.expired(state.today)
    val status = when {
        item.paused -> "Dijeda"
        expired -> "Berakhir ${-days} hari lalu"
        days < 0 -> "Terlambat ${-days} hari"
        days == 0L -> "Jatuh tempo hari ini"
        days == 1L -> "Besok"
        else -> "$days hari lagi"
    }
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val frame = if (open) Modifier.border(2.dp, item.tone(), shape) else Modifier
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceBright).then(frame)) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle)
            .semantics { stateDescription = if (open) "Detail terbuka" else "Detail tertutup" }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ServiceBadge(item.name, item.icon, if (open) 48.dp else 40.dp, item.tone())
                Column(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)) {
                        Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        AwanArt(modeArt(item.manual), Modifier.size(18.dp).semantics {
                            contentDescription = if (item.manual) "Perpanjangan manual" else "Perpanjangan otomatis"
                        })
                        Text(if (item.amount == 0L) "Gratis" else rupiah(item.amount), Modifier.weight(1.25f),
                            textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(status, style = MaterialTheme.typography.bodySmall,
                        color = if (days <= 0 && !item.paused) colors.error else colors.onSurfaceVariant)
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
            }
            if (!item.paused) PaymentTimeline(item, paid?.day, state.today, open)
            if (item.id in state.blockedSubscriptionIds) {
                InlineError("Perpanjangan belum tercatat. Ubah tanggal jatuh tempo berikutnya dan periksa riwayat.")
            }
        }
        if (selected != null) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fact("Akun", account, "account-wallet", Color(0xFFE6F2FF))
                    Fact("Siklus", "${item.cycleDays} hari", "svc-cycle", Color(0xFFFFF0CF))
                    Fact("Perpanjangan", if (item.manual) "Manual" else "Otomatis", modeArt(item.manual),
                        if (item.manual) Color(0xFFFFE7D8) else Color(0xFFDFF5E9), 1.2f)
                }
                if (paid?.recordedOn != null && paid.recordedOn != paid.day) {
                    Note("Pembayaran ${dateLabel(paid.day)} dicatat pada ${dateLabel(paid.recordedOn)}.")
                }
                if (selected != item.nextPaymentDate) Note("Jadwal dipilih: ${dateLabel(selected)}")
                if (item.paused) Note("Jatuh tempo: ${dateLabel(item.nextPaymentDate)}")
                SubscriptionActions(item, account, state, actions, edit, reminders, changed)
            }
        }
    }
}

@Composable
private fun RowScope.Fact(label: String, value: String, image: String, color: Color, weight: Float = 1f) {
    Column(Modifier.weight(weight).fillMaxHeight().background(color, MaterialTheme.shapes.medium).padding(4.dp, 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        AwanArt(image, Modifier.size(33.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", INDONESIAN)

@Composable
private fun PaymentTimeline(item: Subscription, paid: LocalDate?, today: LocalDate, open: Boolean) {
    val start = paid ?: item.startDate
    val end = item.nextPaymentDate
    val length = ChronoUnit.DAYS.between(start, end)
    if (length <= 0) {
        val label = if (end == item.startDate) "Tagihan pertama" else "Jatuh tempo"
        Note("$label · ${dateLabel(end)}", Modifier.padding(top = 6.dp))
        return
    }
    val elapsed = (ChronoUnit.DAYS.between(start, today).toFloat() / length).coerceIn(0f, 1f)
    val colors = MaterialTheme.colorScheme
    val expired = item.expired(today)
    val tone = if (expired) Color(0xFFE57A58) else item.tone()
    val fill = if (expired) tone else lerp(tone, colors.onSurface, .22f)
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = if (open) 10.dp else 5.dp)
        .height(12.dp).progressSemantics(elapsed).semantics { contentDescription = "Waktu berjalan" }) {
        val left = Offset(0f, center.y)
        val right = Offset(size.width, center.y)
        val now = Offset(size.width * elapsed, center.y)
        drawLine(colors.outlineVariant, left, right, 4.dp.toPx())
        drawLine(fill, left, now, 4.dp.toPx())
        drawCircle(fill, 4.dp.toPx(), left)
        drawCircle(colors.outline, 4.dp.toPx(), right)
        drawCircle(colors.surfaceBright, 2.5.dp.toPx(), right)
        drawCircle(if (expired) colors.error else colors.onSurface, 6.dp.toPx(), now)
        drawCircle(tone, 4.dp.toPx(), now)
    }
    Row {
        for (day in listOf(start, end)) {
            val first = day == start
            val label = if (first) {
                if (paid == null) "Mulai" else "Pembayaran terakhir"
            } else if (expired) "Berakhir" else "Jatuh tempo"
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$label ${dateLabel(day)}" },
                horizontalAlignment = if (first) Alignment.Start else Alignment.End) {
                if (open) Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(if (open || today.year != day.year) dateLabel(day) else day.format(shortDay),
                    color = if (!first && expired) colors.error else if (open) colors.onSurface else colors.onSurfaceVariant,
                    style = if (open) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
                    textAlign = if (first) TextAlign.Start else TextAlign.End)
            }
        }
    }
}

@Composable
private fun SubscriptionActions(
    item: Subscription, account: String, state: ScreenState, actions: AppActions,
    edit: () -> Unit, reminders: () -> Unit, changed: (LocalDate?) -> Unit,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var renewing by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.busy
    if (item.manual && !item.paused) {
        val next = CalendarDates.plus(maxOf(state.today, item.nextPaymentDate), item.cycleDays.toLong())
        val first = item.nextPaymentDate == item.startDate
        if (next == null) InlineError("Ubah tanggal atau siklus agar tagihan berikutnya tidak melewati tahun 9999.")
        else {
            PrimaryButton(if (first) "Catat pembayaran" else "Perpanjang sekarang", { renewing = true }, enabled = enabled)
            if (renewing) {
                val existing = state.snapshot.transactions.any { it.id == "renewal_${item.id}_${item.nextPaymentDate}" }
                val note = when {
                    item.amount == 0L -> "Layanan ini gratis. Tidak ada transaksi yang dicatat."
                    existing -> "Pembayaran sudah tercatat. Aureus hanya mengubah jadwal."
                    else -> "Catat ${rupiah(item.amount)} dari $account hari ini. Aureus tidak mengirim uang."
                }
                AlertDialog(onDismissRequest = { if (enabled) renewing = false },
                    title = { Text(if (first) "Pembayaran sudah dilakukan?" else "Sudah diperpanjang?") },
                    text = { Text("${item.name}\n$note\nTagihan berikutnya ${dateLabel(next)}.", Modifier.verticalScroll(rememberScrollState())) },
                    dismissButton = { TextButton(onClick = { renewing = false }, enabled = enabled) { Text("Batal") } },
                    confirmButton = {
                        TextButton(enabled = enabled, onClick = {
                            actions.write(if (existing || item.amount == 0L) "Tagihan diperbarui" else "Pembayaran dicatat", onCommitted = { renewing = false; changed(next) }) { generation ->
                                renewSubscription(item.id, generation)
                            }
                        }) { Text("Konfirmasi") }
                    })
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = edit, enabled = enabled, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
            Text(" Ubah")
        }
        if (!item.expired(state.today)) {
            FilledTonalButton(onClick = {
                val message = when {
                    !item.paused -> "Langganan dijeda"
                    item.manual && item.nextPaymentDate < state.today -> "Langganan sudah berakhir"
                    else -> "Langganan aktif"
                }
                actions.write(message, onCommitted = { changed(null) }) { generation ->
                    updateSubscription(item.copy(paused = !item.paused), generation)
                }
            }, enabled = enabled, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
                Icon(if (item.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null, Modifier.size(18.dp))
                Text(if (item.paused) " Aktifkan" else " Jeda")
            }
        }
        IconButton(onClick = { more = true }, enabled = enabled) { Icon(Icons.Outlined.MoreHoriz, "Opsi lainnya") }
    }
    if (more) AureusSheet(item.name, onDismiss = { more = false }) {
        Note("Mulai ${dateLabel(item.startDate)}")
        if (!item.paused && !item.expired(state.today)) {
            Note("Sekitar ${rupiah((item.amount * 365 + item.cycleDays / 2) / item.cycleDays)} per tahun")
        }
        val rules = state.snapshot.notifications.filter { item.id in it.subscriptionIds }
        if (rules.isNotEmpty()) LedgerRow("Pengingat", subtitle = rules.joinToString("\n") { "H-${it.daysBefore} · ${it.time}" },
            icon = Icons.Outlined.NotificationsNone, onClick = { more = false; reminders() })
        TextButton(onClick = { more = false; deleting = true }, enabled = enabled) {
            Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
            Text(" Hapus langganan", color = MaterialTheme.colorScheme.error)
        }
    }
    if (deleting) ConfirmRemoval("Hapus langganan?",
        "${item.name}\n${rupiah(item.amount)} setiap ${item.cycleDays} hari\n\nAureus akan berhenti mencatat perpanjangan dan melepas pengingatnya. Riwayat tetap tersimpan. Batalkan layanan di penyedia jika ingin berhenti berlangganan.",
        state.busy, dismiss = { deleting = false }) {
        actions.write("Langganan dihapus", onCommitted = { deleting = false; changed(null) }) { generation ->
            deleteSubscription(item.id, generation)
        }
    }
}
