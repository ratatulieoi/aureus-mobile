package com.aureus.moneytracking.ui

import android.app.DatePickerDialog
import android.content.DialogInterface
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.TransactionType
import java.math.BigInteger
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Indonesian: Locale = Locale.forLanguageTag("id-ID")
internal val DayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Indonesian)
internal val MonthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Indonesian)
internal fun rupiah(amount: BigInteger): String = "Rp " + NumberFormat.getIntegerInstance(Indonesian).format(amount)
internal fun rupiah(amount: Long): String = rupiah(BigInteger.valueOf(amount))
internal fun TransactionType.label(): String = if (this == TransactionType.INCOME) "Pemasukan" else "Pengeluaran"

@Composable
internal fun PageHeading(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ErrorNotice(message: String?) {
    if (message != null) Text(message, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

@Composable
internal fun MonthPicker(initial: YearMonth, onDismiss: () -> Unit, onAll: (() -> Unit)? = null,
    onSelect: (YearMonth) -> Unit) {
    var month by remember { mutableStateOf(initial) }
    var yearText by remember { mutableStateOf(initial.year.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih bulan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(month.format(MonthFormat), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = yearText, onValueChange = { input ->
                    yearText = input.filter { it in '0'..'9' }.take(4)
                    yearText.toIntOrNull()?.takeIf { it in 1..9999 }?.let { month = month.withYear(it) }
                }, label = { Text("Tahun") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        if (month.year > 1 || month.monthValue > 1) { month = month.minusMonths(1); yearText = month.year.toString() }
                    },
                        modifier = Modifier.weight(1f)) { Text("Sebelumnya") }
                    OutlinedButton(onClick = {
                        if (month.year < 9999 || month.monthValue < 12) { month = month.plusMonths(1); yearText = month.year.toString() }
                    },
                        modifier = Modifier.weight(1f)) { Text("Berikutnya") }
                }
                TextButton(onClick = { month = YearMonth.now(); yearText = month.year.toString() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Bulan ini") }
                if (onAll != null) TextButton(onClick = onAll) { Text("Semua bulan") }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(month) }, enabled = yearText.toIntOrNull()?.let { it in 1..9999 } == true) { Text("Pilih") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
internal fun DateButton(date: LocalDate, enabled: Boolean, onDate: (LocalDate) -> Unit) {
    val context = LocalContext.current
    val currentConfiguration = LocalConfiguration.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    OutlinedButton(enabled = enabled, onClick = {
        val configuration = Configuration(currentConfiguration).apply { setLocale(Indonesian) }
        val themed = ContextThemeWrapper(context, if (dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert).apply {
            applyOverrideConfiguration(configuration)
        }
        DatePickerDialog(themed, { _, year, month, day -> onDate(LocalDate.of(year, month + 1, day)) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.maxDate = maxOf(System.currentTimeMillis(), date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
            datePicker.updateDate(date.year, date.monthValue - 1, date.dayOfMonth)
            setButton(DialogInterface.BUTTON_POSITIVE, "Pilih", this)
            setButton(DialogInterface.BUTTON_NEGATIVE, "Batal", null as DialogInterface.OnClickListener?)
        }.show()
    }, modifier = Modifier.fillMaxWidth()) {
        Text("Tanggal: ${date.format(DayFormat)}")
    }
}
