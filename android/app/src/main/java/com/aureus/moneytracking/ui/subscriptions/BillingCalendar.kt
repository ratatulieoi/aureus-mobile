package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.ui.design.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal fun Subscription.dueOn(day: LocalDate): Boolean = day == nextPaymentDate ||
    (!paused && !manual && day > nextPaymentDate && ChronoUnit.DAYS.between(nextPaymentDate, day) % cycleDays == 0L)

internal fun Subscription.tone() = when (color.substringBefore(' ')) {
    "bg-blue-200" -> Color(0xFFACD6FF)
    "bg-green-200" -> Color(0xFF8DE3C6)
    "bg-yellow-200" -> Color(0xFFF9DD78)
    "bg-purple-200" -> Color(0xFFD6C4FF)
    "bg-pink-200" -> Color(0xFFFFB6BB)
    else -> Color(0xFFFFC582)
}

@Composable
internal fun BillingCalendar(
    month: YearMonth,
    today: LocalDate,
    items: List<Subscription>,
    selectedDay: LocalDate?,
    changeMonth: (YearMonth?) -> Unit,
    select: (LocalDate, List<Subscription>) -> Unit,
) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val schedule = remember(month, items) {
        (1..month.lengthOfMonth()).associate { day ->
            val date = month.atDay(day)
            date to items.filter { it.dueOn(date) }
        }
    }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(21.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp)
        .semantics { contentDescription = "Kalender tagihan" }
        .background(Color(0xFFEFD596), shape).padding(bottom = 4.dp)) {
        val dayHeight = ((maxWidth + PageGutter * 2) * .091f).coerceIn(33.dp, 39.dp)
        Column(Modifier.fillMaxWidth().background(SubscriptionPaper, shape).padding(start = 10.dp, top = 8.dp, end = 10.dp, bottom = 9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MotionIconButton(tapSound = true, onClick = { changeMonth(month.minusMonths(1)) }, enabled = month > YearMonth.of(1, 1)) {
                    Icon(Icons.Outlined.ChevronLeft, "Bulan sebelumnya")
                }
                MotionTextButton(tapSound = true, onClick = { changeMonth(null) }, modifier = Modifier.weight(1f)
                    .semantics { onClick(label = "Kembali ke bulan ini", action = null) }) {
                    Text(monthLabel(month), Modifier.revealPanel(month), style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = SubscriptionHeadingFont, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold), color = colors.onSurface)
                }
                MotionIconButton(tapSound = true, onClick = { changeMonth(month.plusMonths(1)) }, enabled = month < YearMonth.of(9999, 12)) {
                    Icon(Icons.Outlined.ChevronRight, "Bulan berikutnya")
                }
            }
            Row {
                for (name in listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")) {
                    Box(Modifier.weight(1f).heightIn(min = 28.dp), contentAlignment = Alignment.Center) {
                        Text(name, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            }
            CalendarWeeks(month, offset) { week ->
                Row {
                    repeat(7) { weekday ->
                        val day = week * 7 + weekday - offset + 1
                        if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                        else {
                            val date = month.atDay(day)
                            val due = schedule.getValue(date)
                            val active = due.firstOrNull { !it.paused }
                            val paused = due.isNotEmpty() && active == null
                            val action = if (due.isEmpty()) Modifier else Modifier.motionClick(tapSound = true) { select(date, due) }
                            Box(Modifier.weight(1f).heightIn(min = dayHeight).then(action).semantics(mergeDescendants = true) {
                                contentDescription = buildString {
                                    append(dateLabel(date))
                                    if (date == today) append(", hari ini")
                                    for (item in due) append(", " + item.name + if (item.paused) " dijeda" else "")
                                }
                                if (due.isNotEmpty()) this.selected = date == selectedDay
                            }, contentAlignment = Alignment.Center) {
                                val dateShape = RoundedCornerShape(11.dp)
                                val ring = if (due.isEmpty()) Modifier else Modifier.border(2.dp,
                                    selectionColor(if (date == selectedDay) colors.onSurface else colors.onSurface.copy(alpha = 0f)), dateShape)
                                val fill = active?.tone() ?: if (paused) Color(0xFFECEDEC) else Color.Transparent
                                Box(Modifier.padding(1.dp).widthIn(max = 42.dp).fillMaxWidth()
                                    .heightIn(min = dayHeight - 2.dp).background(fill, dateShape).then(ring),
                                    contentAlignment = Alignment.Center) {
                                    Text(day.toString(), style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = SubscriptionHeadingFont, fontSize = 14.sp,
                                        fontWeight = if (due.isNotEmpty() || date == today) FontWeight.ExtraBold else FontWeight.Bold),
                                        color = when {
                                            due.isNotEmpty() -> Color(0xFF243042)
                                            date < today -> Color(0xFF73808B)
                                            else -> colors.onSurface
                                        },
                                        textDecoration = when {
                                            paused -> TextDecoration.LineThrough
                                            date == today -> TextDecoration.Underline
                                            else -> null
                                        })
                                }
                                if (due.size > 1) Text(due.size.toString(), Modifier.align(Alignment.TopEnd)
                                    .background(colors.onSurface, CircleShape).padding(horizontal = 4.dp),
                                    color = colors.surface, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.offset(x = maxWidth * .16f, y = (-10).dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) { Spacer(Modifier.size(7.dp, 22.dp).background(colors.onSurface, CircleShape)) }
        }
        Row(Modifier.align(Alignment.TopEnd).offset(x = -(maxWidth * .21f), y = (-10).dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) { Spacer(Modifier.size(7.dp, 22.dp).background(colors.onSurface, CircleShape)) }
        }
    }
}

@Composable
internal fun CalendarWeeks(month: YearMonth, offset: Int, week: @Composable (Int) -> Unit) {
    Column(Modifier.resizePanel().revealPanel(month)) {
        key(month) {
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week(it) }
        }
    }
}
