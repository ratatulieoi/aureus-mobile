package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    Box(Modifier.size(size).background(tone, RoundedCornerShape(size * .35f)), contentAlignment = Alignment.Center) {
        if (icon != null) AwanArt(icon, Modifier.fillMaxSize(.79f))
        else {
            val initial = name.trim().let { if (it.isEmpty()) "+" else it.substring(0, Character.offsetByCodePoints(it, 0, 1)) }
            Text(initial.uppercase(INDONESIAN), Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = SubscriptionHeadingFont, fontWeight = FontWeight.ExtraBold))
        }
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
    val shape = RoundedCornerShape(18.dp)
    val frame = selectionColor(if (open) item.tone() else item.tone().copy(alpha = 0f))
    Column(Modifier.fillMaxWidth().background(frame, shape)
        .padding(bottom = if (open) 3.dp else 0.dp).clip(shape).background(SubscriptionPaper)
        .border(2.dp, frame, shape).resizePanel()) {
        Column(Modifier.fillMaxWidth().motionClick(tapSound = true, onClick = toggle)
            .semantics { stateDescription = if (open) "Detail terbuka" else "Detail tertutup" }
            .padding(start = 14.dp, end = 14.dp, top = if (open) 14.dp else 10.dp, bottom = 8.dp)) {
            BoxWithConstraints {
                val compact = maxWidth < 290.dp
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp)) {
                    ServiceBadge(item.name, item.icon, if (open && !compact) 49.dp else if (compact) 36.dp else 39.dp, item.tone())
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = if (compact) 14.sp else 15.sp, fontWeight = FontWeight.Bold,
                                lineHeight = 21.sp, letterSpacing = (-.375).sp))
                            Row(Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * .45f),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                AwanArt(modeArt(item.manual), Modifier.size(16.dp).semantics {
                                    contentDescription = if (item.manual) "Perpanjangan manual" else "Perpanjangan otomatis"
                                })
                                Text(if (item.amount == 0L) "Gratis" else rupiah(item.amount),
                                    textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = SubscriptionHeadingFont, fontWeight = FontWeight.ExtraBold,
                                        fontSize = if (compact) 14.sp else 15.sp, letterSpacing = (-.435).sp))
                            }
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
                            color = if (days <= 0 && !item.paused) colors.error else colors.onSurfaceVariant)
                    }
                    val angle = animateFloatAsState(if (open) 180f else 0f,
                        tween(if (motionEnabled()) 210 else 0), label = "Subscription details")
                    Icon(Icons.Outlined.ExpandMore, null,
                        Modifier.size(if (compact) 13.dp else 15.dp).graphicsLayer { rotationZ = angle.value })
                }
            }
            if (!item.paused) PaymentTimeline(item, paid?.day, state.today, open)
            if (item.id in state.blockedSubscriptionIds) {
                InlineError("Perpanjangan belum tercatat. Ubah tanggal jatuh tempo berikutnya dan periksa riwayat.")
            }
        }
        if (selected != null) {
            Column(Modifier.revealPanel(selected).padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fact("Akun", account, "account-wallet", Color(0xFFE6F2FF))
                    Fact("Siklus", "${item.cycleDays} hari", "svc-cycle", Color(0xFFFFF0CF))
                    Fact("Perpanjangan", if (item.manual) "Manual" else "Otomatis", modeArt(item.manual),
                        if (item.manual) Color(0xFFFFE7D8) else Color(0xFFDFF5E9), 1.12f)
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
    Column(Modifier.weight(weight).fillMaxHeight().background(color, RoundedCornerShape(15.dp)).padding(2.dp, 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        AwanArt(image, Modifier.size(33.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            textAlign = TextAlign.Center, color = Color(0xFF435665))
        Text(value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall.copy(
            fontFamily = SubscriptionHeadingFont, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
            letterSpacing = (-.3).sp), textAlign = TextAlign.Center)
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
        Note("$label · ${if (today.year == end.year) end.format(shortDay) else dateLabel(end)}", Modifier.padding(top = 6.dp))
        return
    }
    val elapsed = (ChronoUnit.DAYS.between(start, today).toFloat() / length).coerceIn(0f, 1f)
    val colors = MaterialTheme.colorScheme
    val expired = item.expired(today)
    val tone = if (expired) Color(0xFFE57A58) else item.tone()
    val fill = if (expired) tone else lerp(tone, Color(0xFF164464), .22f)
    Canvas(Modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp,
        top = if (open) 15.dp else 9.dp, bottom = if (open) 9.dp else 5.dp)
        .height(4.dp).progressSemantics(elapsed).semantics { contentDescription = "Waktu berjalan" }) {
        val left = Offset(0f, center.y)
        val right = Offset(size.width, center.y)
        val now = Offset(size.width * elapsed, center.y)
        drawLine(Color(0xFFDCE4E8), left, right, 4.dp.toPx())
        drawLine(fill, left, now, 4.dp.toPx())
        drawCircle(fill, 4.dp.toPx(), left)
        drawCircle(Color(0xFF8396A2), 4.dp.toPx(), right)
        drawCircle(SubscriptionPaper, 2.5.dp.toPx(), right)
        drawCircle(if (expired) Color(0xFF92331F) else colors.onSurface, 5.5.dp.toPx(), now)
        drawCircle(tone, 3.5.dp.toPx(), now)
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
                    style = if (open) MaterialTheme.typography.titleSmall.copy(fontFamily = SubscriptionHeadingFont,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = (-.3).sp) else MaterialTheme.typography.labelSmall,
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
    val tap = rememberTapSound()
    if (item.manual && !item.paused) {
        val next = CalendarDates.plus(maxOf(state.today, item.nextPaymentDate), item.cycleDays.toLong())
        val first = item.nextPaymentDate == item.startDate
        if (next == null) InlineError("Ubah tanggal atau siklus agar tagihan berikutnya tidak melewati tahun 9999.")
        else {
            val renew = remember { MutableInteractionSource() }
            Button(onClick = { tap(); renewing = true }, enabled = enabled, interactionSource = renew,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(renew, enabled), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = SubscriptionPaper)) {
                Icon(Icons.Outlined.Check, null, Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
                Text(if (first) "Catat pembayaran" else "Perpanjang sekarang", textAlign = TextAlign.Center)
            }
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
                    dismissButton = { MotionTextButton(tapSound = true, onClick = { renewing = false }, enabled = enabled) { Text("Batal") } },
                    confirmButton = {
                        MotionTextButton(enabled = enabled, onClick = {
                            actions.write(if (existing || item.amount == 0L) "Tagihan diperbarui" else "Pembayaran dicatat", onCommitted = { renewing = false; changed(next) }) { generation ->
                                renewSubscription(item.id, generation)
                            }
                        }) { Text("Konfirmasi") }
                    })
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val change = remember { MutableInteractionSource() }
        FilledTonalButton(onClick = { tap(); edit() }, enabled = enabled, interactionSource = change,
            modifier = Modifier.weight(1f).heightIn(min = 44.dp).pressMotion(change, enabled),
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
            contentPadding = PaddingValues(6.dp)) {
            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
            Text(" Ubah")
        }
        if (!item.expired(state.today)) {
            val pause = remember { MutableInteractionSource() }
            FilledTonalButton(onClick = {
                val message = when {
                    !item.paused -> "Langganan dijeda"
                    item.manual && item.nextPaymentDate < state.today -> "Langganan sudah berakhir"
                    else -> "Langganan aktif"
                }
                actions.write(message, onCommitted = { changed(null) }) { generation ->
                    updateSubscription(item.copy(paused = !item.paused), generation)
                }
            }, enabled = enabled, interactionSource = pause,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).pressMotion(pause, enabled),
                shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                contentPadding = PaddingValues(6.dp)) {
                Icon(if (item.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null, Modifier.size(18.dp))
                Text(if (item.paused) " Aktifkan" else " Jeda")
            }
        }
        MotionIconButton(tapSound = true, onClick = { more = true }, enabled = enabled) { Icon(Icons.Outlined.MoreHoriz, "Opsi lainnya") }
    }
    if (more) AureusSheet(item.name, onDismiss = { more = false }) {
        Note("Mulai ${dateLabel(item.startDate)}")
        if (!item.paused && !item.expired(state.today)) {
            Note("Sekitar ${rupiah((item.amount * 365 + item.cycleDays / 2) / item.cycleDays)} per tahun")
        }
        val rules = state.snapshot.notifications.filter { item.id in it.subscriptionIds }
        if (rules.isNotEmpty()) LedgerRow("Pengingat", subtitle = rules.joinToString("\n") { "H-${it.daysBefore} · ${it.time}" },
            icon = Icons.Outlined.NotificationsNone, onClick = { more = false; reminders() })
        MotionTextButton(tapSound = true, onClick = { more = false; deleting = true }, enabled = enabled) {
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
