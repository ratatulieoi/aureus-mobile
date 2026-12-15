package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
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
    val shape = MaterialTheme.shapes.large
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp).background(Color(0xFFEFD596), shape).padding(bottom = 4.dp)) {
        Column(Modifier.fillMaxWidth().background(colors.surfaceBright, shape).padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { changeMonth(month.minusMonths(1)) }, enabled = month > YearMonth.of(1, 1)) {
                    Icon(Icons.Outlined.ChevronLeft, "Bulan sebelumnya")
                }
                TextButton(onClick = { changeMonth(null) }, modifier = Modifier.weight(1f)
                    .semantics { onClick(label = "Kembali ke bulan ini", action = null) }) {
                    Text(monthLabel(month), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                }
                IconButton(onClick = { changeMonth(month.plusMonths(1)) }, enabled = month < YearMonth.of(9999, 12)) {
                    Icon(Icons.Outlined.ChevronRight, "Bulan berikutnya")
                }
            }
            Row {
                for (name in listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(name, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { weekday ->
                        val day = week * 7 + weekday - offset + 1
                        if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                        else {
                            val date = month.atDay(day)
                            val due = schedule.getValue(date)
                            val active = due.firstOrNull { !it.paused }
                            val paused = due.isNotEmpty() && active == null
                            val action = if (due.isEmpty()) Modifier else Modifier.clickable(role = Role.Button) { select(date, due) }
                            Box(Modifier.weight(1f).heightIn(min = 42.dp).then(action).semantics(mergeDescendants = true) {
                                contentDescription = buildString {
                                    append(dateLabel(date))
                                    if (date == today) append(", hari ini")
                                    for (item in due) append(", " + item.name + if (item.paused) " dijeda" else "")
                                }
                                if (due.isNotEmpty()) this.selected = date == selectedDay
                            }, contentAlignment = Alignment.Center) {
                                val ring = if (date == selectedDay) Modifier.border(2.dp, colors.onSurface, CircleShape) else Modifier
                                val fill = active?.tone() ?: if (paused) colors.surfaceVariant else Color.Transparent
                                Box(Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp).background(fill, CircleShape).then(ring),
                                    contentAlignment = Alignment.Center) {
                                    Text(day.toString(), style = MaterialTheme.typography.titleSmall,
                                        color = if (date < today && due.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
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
        Row(Modifier.fillMaxWidth().offset(y = (-10).dp), horizontalArrangement = Arrangement.SpaceAround) {
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(2) { Spacer(Modifier.size(7.dp, 22.dp).background(colors.onSurface, CircleShape)) }
                }
            }
        }
    }
}
