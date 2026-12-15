package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionDraft
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal object CalendarDates {
    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val instantPattern = Regex(
        """([0-9]{4}-[0-9]{2}-[0-9]{2})T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]{1,3})?(?:Z|[+-](?:0[0-9]|1[0-3]):[0-5][0-9]|[+-]14:00)""",
    )

    fun day(value: String, path: String): LocalDate {
        if (!datePattern.matches(value)) invalid(path, "tanggal harus YYYY-MM-DD")
        val date = try {
            LocalDate.parse(value)
        } catch (_: DateTimeException) {
            invalid(path, "tanggal tidak valid")
        }
        if (date.year !in 1..9999) invalid(path, "tahun tidak valid")
        return date
    }

    fun instant(value: String, path: String, legacy: Boolean, zone: ZoneId): Instant {
        val text = value.jsTrim()
        if (legacy && datePattern.matches(text)) return local(day(text, path), LocalTime.NOON, zone, path)
        val match = instantPattern.matchEntire(text) ?: invalid(path, "instant ISO tidak valid")
        day(match.groupValues[1], path)
        return try {
            validateInstant(OffsetDateTime.parse(text).toInstant(), path)
        } catch (_: DateTimeException) {
            invalid(path, "instant ISO tidak valid")
        }
    }

    fun manual(draft: TransactionDraft, original: Transaction?, now: Instant, zone: ZoneId): Instant {
        val previous = original?.let { validateInstant(it.date).atZone(zone) }
        // Imported dates may be in the future or in the second occurrence of a repeated hour.
        if (previous != null && previous.toLocalDate() == draft.date) return previous.toInstant()
        if (draft.date.year !in 1..9999) invalid("date", "tanggal tidak valid")
        val current = now.truncatedTo(ChronoUnit.MILLIS).atZone(zone)
        if (draft.date > current.toLocalDate()) invalid("date", "tanggal tidak boleh di masa depan")
        if (previous == null && draft.date == current.toLocalDate()) return validateInstant(current.toInstant())
        return local(draft.date, (previous ?: current).toLocalTime(), zone, "date")
    }

    private fun local(date: LocalDate, clock: LocalTime, zone: ZoneId, path: String): Instant {
        val at = date.atTime(clock).atZone(zone)
        if (at.toLocalDate() != date) invalid(path, "tanggal tidak tersedia di zona waktu ini")
        return validateInstant(at.toInstant(), path)
    }

    fun plus(day: LocalDate, days: Long): LocalDate? = try {
        day.plusDays(days).takeIf { it.year in 1..9999 }
    } catch (_: DateTimeException) {
        null
    } catch (_: ArithmeticException) {
        null
    }
}
