package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import kotlin.math.abs
import kotlin.math.ceil

internal fun modeArt(manual: Boolean) = if (manual) "svc-tap" else "svc-auto"

@Composable
internal fun ServiceBadge(name: String, icon: String?, size: Dp, tone: ServiceTone) {
    Box(Modifier.size(size).background(tone.accent, RoundedCornerShape(size * .35f)), contentAlignment = Alignment.Center) {
        if (icon != null) AwanArt(icon, Modifier.fillMaxSize(.79f))
        else {
            val initial = name.trim().let { if (it.isEmpty()) "+" else it.substring(0, Character.offsetByCodePoints(it, 0, 1)) }
            Text(initial.uppercase(INDONESIAN), Modifier.clearAndSetSemantics {},
                color = if (isNight) MaterialTheme.colorScheme.onPrimary else Color.Unspecified,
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
    changed: (LocalDate?) -> Unit,
) {
    val open = selected != null
    val motion = motionEnabled()
    val details = updateTransition(selected, label = "Subscription details")
    val highlight = details.animateFloat(
        transitionSpec = { if (motion) tween(330, easing = CardEasing) else snap() },
        label = "Card outline and arrow",
    ) { if (it != null) 1f else 0f }
    val days = ChronoUnit.DAYS.between(state.today, item.nextPaymentDate)
    val expired = item.expired(state.today)
    val dayCount = groupDigits(abs(days).toString())
    val status = when {
        item.paused -> "Dijeda"
        expired -> "Berakhir $dayCount hari lalu"
        days < 0 -> "Terlambat $dayCount hari"
        days == 0L -> "Jatuh tempo hari ini"
        days == 1L -> "Besok"
        else -> "$dayCount hari lagi"
    }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val progress = highlight.value.coerceIn(0f, 1f)
    val tone = item.tone()
    val frame = tone.accent.copy(alpha = progress)
    Column(Modifier.fillMaxWidth().background(frame, shape)
        .padding(bottom = 3.dp * progress).clip(shape).background(tone.card)
        .border(2.dp, frame, shape)) {
        Column(Modifier.fillMaxWidth().motionClick(tapSound = true, onClick = toggle,
            onClickLabel = if (open) "Tutup detail dan tindakan" else "Buka detail dan tindakan")
            .semantics { stateDescription = if (open) "Detail terbuka" else "Detail tertutup" }
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)) {
            BoxWithConstraints {
                val compact = maxWidth < 290.dp
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp)) {
                    ServiceBadge(item.name, item.icon, if (compact) 36.dp else 39.dp, tone)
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
                                RollingText(if (item.amount == 0L) "Gratis" else rupiah(item.amount),
                                    textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = SubscriptionHeadingFont, fontWeight = FontWeight.ExtraBold,
                                        fontSize = if (compact) 14.sp else 15.sp, letterSpacing = (-.435).sp))
                            }
                        }
                        RollingText(status, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
                            color = if (days <= 0 && !item.paused) colors.error else colors.onSurfaceVariant)
                    }
                    Icon(Icons.Outlined.ExpandMore, null,
                        Modifier.size(if (compact) 13.dp else 15.dp).graphicsLayer { rotationZ = 180f * highlight.value })
                }
            }
            if (!item.paused) Column(Modifier.fillMaxWidth().resizePanel()) {
                PaymentTimeline(item, paid?.day, state.today, open, tone)
            }
            if (item.id in state.blockedSubscriptionIds) {
                InlineError("Perpanjangan belum tercatat. Ubah tanggal jatuh tempo berikutnya dan periksa riwayat.")
            }
        }
        if (item.manual && !item.paused) RenewalAction(item, account, state, actions, changed)
        details.AnimatedVisibility(
            visible = { it != null },
            modifier = if (open) Modifier else Modifier.clearAndSetSemantics {},
            enter = if (motion) OpenDetails else EnterTransition.None,
            exit = if (motion) CloseDetails else ExitTransition.None,
        ) {
            val day = selected ?: details.currentState
            val controls = Modifier.unfoldActions(this)
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val night = isNight
                    Fact("Akun", account, "account-wallet", if (night) colors.surface else Color(0xFFE6F2FF))
                    Fact("Siklus", "${groupDigits(item.cycleDays.toString())} hari", "svc-cycle",
                        if (night) colors.surface else Color(0xFFFFF0CF))
                    Fact("Perpanjangan", if (item.manual) "Manual" else "Otomatis", modeArt(item.manual),
                        when {
                            night -> colors.surface
                            item.manual -> Color(0xFFFFE7D8)
                            else -> Color(0xFFDFF5E9)
                        }, 1.12f)
                }
                if (item.paused) Note("Jatuh tempo: ${dateLabel(item.nextPaymentDate)}")
                if (paid?.recordedOn != null && paid.recordedOn != paid.day) {
                    Note("Pembayaran ${dateLabel(paid.day)} dicatat pada ${dateLabel(paid.recordedOn)}.")
                }
                if (day != null && day != item.nextPaymentDate) Note("Jadwal dipilih: ${dateLabel(day)}")
                SubscriptionActions(item, state, actions, edit, changed, open, controls)
            }
        }
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", INDONESIAN)

@Composable
private fun PaymentTimeline(item: Subscription, paid: LocalDate?, today: LocalDate, open: Boolean, tone: ServiceTone) {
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
    val progress = if (motionEnabled()) animateFloatAsState(
        elapsed, tween(360, easing = CardEasing), label = "Siklus tagihan",
    ) else null
    val night = isNight
    val fill = when {
        expired -> colors.error
        night -> tone.accent
        else -> Color(0xFF3387CF)
    }
    val bubble = if (night) fill else Ink
    val track = if (night) Color(0xFF526D89) else Color(0xFFD7E5EE)
    val pastDot = tone.card
    val futureDot = if (night) colors.outline else Color(0xFF9EB5C6)
    val marker = today.coerceIn(start, end)
    val measurer = rememberTextMeasurer()
    val label = measurer.measure(marker.dayOfMonth.toString(),
        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = if (night) colors.onPrimary else Color.White))
    val bubbleHeight = with(LocalDensity.current) { label.size.height.toDp() + 2.dp }
    val pointer = remember { Path() }
    Canvas(
        Modifier.fillMaxWidth().padding(top = if (open) 10.dp else 6.dp, bottom = if (open) 5.dp else 1.dp)
            .height(bubbleHeight + 12.dp).progressSemantics(elapsed).semantics {
                contentDescription = if (marker == today) "Hari ini, ${dateLabel(today)}" else "Waktu berjalan"
            },
    ) {
        val stroke = 3.5.dp.toPx()
        val span = size.width - stroke
        if (span <= 0f) return@Canvas
        val height = bubbleHeight.toPx()
        val y = height + 5.dp.toPx()
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun position(fraction: Float) = stroke / 2 + span * (if (rtl) 1f - fraction else fraction)
        val fraction = progress?.value ?: elapsed
        val tip = position(fraction)
        val origin = Offset(position(0f), y)
        drawLine(track, origin, Offset(position(1f), y), stroke, StrokeCap.Round)
        if (fraction > 0f) drawLine(fill, origin, Offset(tip, y), stroke, StrokeCap.Round)

        // Thin out whole weeks only when their dots would crowd each other.
        val weekStep = 7L * ceil(7.dp.toPx() / (span * 7 / length)).toLong().coerceAtLeast(1L)
        for (day in weekStep until length step weekStep) {
            val at = day.toFloat() / length
            drawCircle(if (at <= fraction) pastDot else futureDot,
                1.25.dp.toPx(), Offset(position(at), y))
        }

        // Clamp only the bubble. The pointer still reaches the exact first and last day.
        val width = maxOf(28.dp.toPx(), label.size.width + 10.dp.toPx()).coerceAtMost(size.width)
        val left = (tip - width / 2).coerceIn(0f, size.width - width)
        val centerX = left + width / 2
        val base = minOf(6.dp.toPx(), width / 4)
        pointer.rewind()
        pointer.moveTo(centerX - base, height - 2.dp.toPx())
        pointer.lineTo(tip, y + 1.dp.toPx())
        pointer.lineTo(centerX + base, height - 2.dp.toPx())
        pointer.close()
        drawPath(pointer, bubble)
        drawRoundRect(bubble, Offset(left, 0f), Size(width, height), CornerRadius(6.dp.toPx()))
        drawText(label, topLeft = Offset(centerX - label.size.width / 2f, (height - label.size.height) / 2))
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
private fun RowScope.Fact(label: String, value: String, image: String, color: Color, weight: Float = 1f) {
    Column(Modifier.weight(weight).fillMaxHeight().background(color, RoundedCornerShape(15.dp)).padding(2.dp, 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        AwanArt(image, Modifier.size(33.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            textAlign = TextAlign.Center, color = if (isNight) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF435665))
        Text(value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleSmall.copy(
            fontFamily = SubscriptionHeadingFont, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
            letterSpacing = (-.3).sp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun RenewalAction(
    item: Subscription, account: String, state: ScreenState, actions: AppActions, changed: (LocalDate?) -> Unit,
) {
    var renewing by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.busy
    val tap = rememberTapSound()
    Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
        val next = CalendarDates.plus(maxOf(state.today, item.nextPaymentDate), item.cycleDays.toLong())
        val first = item.nextPaymentDate == item.startDate
        if (next == null) InlineError("Ubah tanggal atau siklus agar tagihan berikutnya tidak melewati tahun 9999.")
        else {
            val renew = remember { MutableInteractionSource() }
            val label = if (first) "Catat pembayaran" else "Perpanjang sekarang"
            Button(onClick = { tap(); renewing = true }, enabled = enabled, interactionSource = renew,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(renew, enabled)
                    .semantics { contentDescription = "$label untuk ${item.name}" },
                shape = RoundedCornerShape(16.dp), colors = subscriptionButtonColors()) {
                Icon(Icons.Outlined.Check, null, Modifier.size(19.dp))
                Spacer(Modifier.width(7.dp))
                Text(label, textAlign = TextAlign.Center)
            }
            if (renewing) {
                val existing = state.snapshot.transactions.any { it.id == "renewal_${item.id}_${item.nextPaymentDate}" }
                val note = when {
                    item.amount == 0L -> "Langganan gratis."
                    existing -> "Pembayaran sudah tercatat."
                    else -> "Catat ${rupiah(item.amount)} dari $account hari ini."
                }
                AlertDialog(onDismissRequest = { if (enabled) renewing = false },
                    title = { Text(if (first) "Pembayaran sudah dilakukan?" else "Sudah diperpanjang?") },
                    text = { Text("${item.name}\n$note\nTagihan berikutnya: ${dateLabel(next)}.", Modifier.verticalScroll(rememberScrollState())) },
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubscriptionActions(
    item: Subscription, state: ScreenState, actions: AppActions,
    edit: () -> Unit, changed: (LocalDate?) -> Unit,
    open: Boolean, modifier: Modifier,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val enabled = open && !state.busy
    val tap = rememberTapSound()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val change = remember { MutableInteractionSource() }
            FilledTonalButton(onClick = { tap(); edit() }, enabled = enabled, interactionSource = change,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressMotion(change, enabled),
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).pressMotion(pause, enabled),
                    shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                    contentPadding = PaddingValues(6.dp)) {
                    Icon(if (item.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, null, Modifier.size(18.dp))
                    Text(if (item.paused) " Aktifkan" else " Jeda")
                }
            }
        }
        MotionIconButton(tapSound = true, onClick = { more = true }, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.MoreHoriz, "Opsi lainnya")
        }
    }
    if (more) AureusSheet(item.name, onDismiss = { more = false }) {
        Note("Mulai ${dateLabel(item.startDate)}")
        if (!item.paused && !item.expired(state.today)) {
            Note("Sekitar ${rupiah((item.amount * 365 + item.cycleDays / 2) / item.cycleDays)} per tahun")
        }
        MotionTextButton(tapSound = true, onClick = { more = false; deleting = true }, enabled = enabled) {
            val tint = if (isNight && !enabled) LocalContentColor.current else MaterialTheme.colorScheme.error
            Icon(Icons.Outlined.DeleteOutline, null, tint = tint)
            Text(" Hapus langganan", color = tint)
        }
    }
    if (deleting) ConfirmRemoval("Hapus langganan?",
        "${item.name}\n${rupiah(item.amount)} setiap ${groupDigits(item.cycleDays.toString())} hari\n\nPencatatan dan pengingat untuk langganan ini akan berhenti. Riwayat pembayaran tetap tersimpan.",
        state.busy, dismiss = { deleting = false }) {
        actions.write("Langganan dihapus", onCommitted = { deleting = false; changed(null) }) { generation ->
            deleteSubscription(item.id, generation)
        }
    }
}
