package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.domain.INDONESIAN
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

private val dayFormat = DateTimeFormatter.ofPattern("ddMMuuuu").withResolverStyle(ResolverStyle.STRICT)
internal fun dayText(date: LocalDate): String = date.format(dayFormat)
internal fun parseDay(text: String): LocalDate? = try {
    LocalDate.parse(text, dayFormat).takeIf { it.year in 1..9999 }
} catch (_: DateTimeParseException) {
    null
}

@Composable
internal fun DayField(label: String, text: String, fallback: LocalDate, enabled: Boolean, change: (String) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val tap = rememberTapSound()
    val date = parseDay(text) ?: fallback
    LedgerRow(label, modifier = Modifier.dimWhenDisabled(enabled), subtitle = dateLabel(date), art = "svc-cycle",
        onClick = if (enabled) ({ tap(); picking = true }) else null) {
        Icon(Icons.Outlined.CalendarMonth, "Pilih ${label.lowercase(INDONESIAN)}")
    }
    if (picking) CalendarSheet(label, date, LocalDate.now(), true, { change(dayText(it)); picking = false }, { picking = false })
}

@Composable
internal fun CalendarSheet(title: String, selected: LocalDate, today: LocalDate, future: Boolean,
    pick: (LocalDate) -> Unit, dismiss: () -> Unit) {
    var month by rememberSaveable { mutableStateOf(YearMonth.from(selected)) }
    val tap = rememberTapSound()
    fun choose(date: LocalDate) {
        if (date != selected) tap()
        pick(date)
    }
    val last = if (future) YearMonth.of(9999, 12) else YearMonth.from(today)
    AureusSheet(title, onDismiss = dismiss) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val current = remember { MutableInteractionSource() }
            val adjacent = remember { MutableInteractionSource() }
            FilledTonalButton(onClick = { choose(today) }, interactionSource = current,
                modifier = Modifier.weight(1f).pressMotion(current)) { Text("Hari ini") }
            FilledTonalButton(onClick = { choose(today.plusDays(if (future) 1L else -1L)) },
                interactionSource = adjacent, modifier = Modifier.weight(1f).pressMotion(adjacent)) {
                Text(if (future) "Besok" else "Kemarin")
            }
        }
        com.aureus.moneytracking.ui.history.MonthControl(month, YearMonth.from(today), onMonth = { month = it.coerceAtMost(last) }, latest = last)
        Row(Modifier.fillMaxWidth()) {
            listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min").forEach { name ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(name, style = MaterialTheme.typography.labelMedium) }
            }
        }
        val first = month.atDay(1).dayOfWeek.value - 1
        val colors = MaterialTheme.colorScheme
        val night = isNight
        CalendarWeeks(month, first) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { column ->
                    val n = week * 7 + column + 1 - first
                    if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f)) else {
                        val date = month.atDay(n)
                        val enabled = future || date <= today
                        val source = remember { MutableInteractionSource() }
                        Surface(onClick = { choose(date) }, enabled = enabled, interactionSource = source,
                            modifier = Modifier.weight(1f).padding(1.dp).pressMotion(source, enabled)
                                .semantics { contentDescription = dateLabel(date) },
                            shape = MaterialTheme.shapes.small,
                            color = when (date) {
                                selected -> if (night) colors.primary else colors.primaryContainer
                                today -> colors.secondaryContainer
                                else -> colors.surface
                            }) {
                            Box(Modifier.heightIn(min = 42.dp), contentAlignment = Alignment.Center) {
                                RollingText(n.toString(), Modifier.dimWhenDisabled(enabled), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}
