package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import android.app.TimePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.domain.INDONESIAN
import com.aureus.moneytracking.ui.design.dateLabel
import java.time.LocalDate
import java.time.LocalTime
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
    LedgerRow(label, subtitle = dateLabel(date), art = "svc-cycle", onClick = if (enabled) ({ tap(); picking = true }) else null) {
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
                                selected -> MaterialTheme.colorScheme.primaryContainer
                                today -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surface
                            }) {
                            Box(Modifier.heightIn(min = 42.dp), contentAlignment = Alignment.Center) {
                                RollingText(n.toString(), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TimeField(time: String, enabled: Boolean, change: (String) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val tap = rememberTapSound()
    val source = remember { MutableInteractionSource() }
    val current = remember(time) { LocalTime.parse(time) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = { tap(); focus.clearFocus(); picking = true }, enabled = enabled, interactionSource = source,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source, enabled),
        ) {
            Icon(Icons.Outlined.Schedule, null)
            Spacer(Modifier.width(8.dp))
            RollingText("Waktu $time")
        }
        TimeRuler(current, enabled, change)
    }
    if (picking && enabled) {
        val context = pickerContext()
        DisposableEffect(context) {
            val picker = TimePickerDialog(
                context, { _, hour, minute -> change(LocalTime.of(hour, minute).toString()) },
                current.hour, current.minute, true,
            )
            picker.setOnDismissListener { picking = false }
            picker.show()
            picker.getButton(DialogInterface.BUTTON_POSITIVE)?.text = "Gunakan waktu"
            onDispose { picker.setOnDismissListener(null); picker.dismiss() }
        }
    }
}

@Composable
private fun pickerContext(): Context {
    val base = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(base, dark) {
        val theme = if (dark) android.R.style.Theme_Material else android.R.style.Theme_Material_Light
        ContextThemeWrapper(base, theme).apply {
            applyOverrideConfiguration(Configuration().apply { setLocale(INDONESIAN) })
        }
    }
}
