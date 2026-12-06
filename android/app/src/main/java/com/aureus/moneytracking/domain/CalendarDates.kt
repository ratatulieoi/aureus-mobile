package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionDraft
import java.time.*

internal object CalendarDates {
    fun day(value: String, path: String): LocalDate {
        if (!Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(value)) invalid(path, "tanggal harus YYYY-MM-DD")
        return try { LocalDate.parse(value).also { if (it.year !in 1..9999) invalid(path, "tahun tidak valid") } }
        catch (_: DateTimeException) { invalid(path, "tanggal tidak valid") }
    }

    fun instant(value: String, path: String, legacy: Boolean, zone: ZoneId): Instant {
        val text = value.jsTrim()
        if (legacy && Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(text)) {
            return validateInstant(day(text, path).atTime(12, 0).atZone(zone).toInstant(), path)
        }
        val match = Regex("([0-9]{4}-[0-9]{2}-[0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\\.([0-9]{1,3}))?(Z|[+-]([0-9]{2}):([0-9]{2}))").matchEntire(text)
            ?: invalid(path, "instant ISO tidak valid")
        day(match.groupValues[1], path)
        val offsetHours = match.groupValues[7].toIntOrNull() ?: 0
        val offsetMinutes = match.groupValues[8].toIntOrNull() ?: 0
        if (offsetHours > 14 || offsetMinutes > 59 || offsetHours == 14 && offsetMinutes != 0) invalid(path, "offset tidak valid")
        return try { validateInstant(OffsetDateTime.parse(text).toInstant(), path) }
        catch (_: DateTimeException) { invalid(path, "instant ISO tidak valid") }
    }

    fun manual(draft: TransactionDraft, original: Transaction?, now: Instant, zone: ZoneId): Instant {
        if (draft.date.year !in 1..9999) invalid("date", "tanggal tidak valid")
        if (original != null && validateInstant(original.date).atZone(zone).toLocalDate() == draft.date) return original.date
        if (draft.date > now.atZone(zone).toLocalDate()) invalid("date", "tanggal tidak boleh di masa depan")
        val clock = (original?.date ?: now).atZone(zone).toLocalTime().withNano(((original?.date ?: now).nano / 1_000_000) * 1_000_000)
        return validateInstant(draft.date.atTime(clock).atZone(zone).toInstant())
    }

    fun plus(day: LocalDate, days: Long): LocalDate? = try { day.plusDays(days).takeIf { it.year in 1..9999 } } catch (_: DateTimeException) { null }
}
