package com.aureus.moneytracking.ui.design

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Indonesian = Locale.forLanguageTag("id-ID")
private val DayFormat = DateTimeFormatter.ofPattern("d MMMM uuuu", Indonesian)
private val MonthFormat = DateTimeFormatter.ofPattern("MMMM uuuu", Indonesian)

fun dateLabel(date: LocalDate): String = date.format(DayFormat)
fun monthLabel(month: YearMonth): String = month.format(MonthFormat)

fun rupiah(amount: Long, signed: Boolean = false): String = rupiah(BigInteger.valueOf(amount), signed)

fun rupiah(amount: BigInteger, signed: Boolean = false): String = buildString {
    when {
        amount.signum() < 0 -> append('−')
        signed && amount.signum() > 0 -> append('+')
    }
    append("Rp")
    val digits = amount.abs().toString()
    digits.forEachIndexed { index, digit ->
        if (index > 0 && (digits.length - index) % 3 == 0) append('.')
        append(digit)
    }
}

@Composable
fun MoneyText(
    amount: Long,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = LocalContentColor.current,
    align: TextAlign = TextAlign.End,
) = MoneyText(BigInteger.valueOf(amount), modifier, signed, style, color, align)

@Composable
fun MoneyText(
    amount: BigInteger,
    modifier: Modifier = Modifier,
    signed: Boolean = false,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = LocalContentColor.current,
    align: TextAlign = TextAlign.End,
) {
    Text(
        text = AnnotatedString(rupiah(amount, signed)),
        modifier = modifier,
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color,
        textAlign = align,
    )
}
