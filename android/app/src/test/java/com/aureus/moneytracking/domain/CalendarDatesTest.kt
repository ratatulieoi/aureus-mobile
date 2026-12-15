package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.BackupValidationException
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionDraft
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CalendarDatesTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val newYork = ZoneId.of("America/New_York")
    private val now = Instant.parse("2026-02-28T17:00:00.987654321Z")
    private val draft = TransactionDraft(EXPENSE, 15_000, "Belanja", "Nasi", LocalDate.parse("2026-03-01"))
    private val original = Transaction("tx", EXPENSE, 15_000, "Belanja", "Nasi", Instant.parse("2026-03-15T03:30:04.005Z"))

    @Test fun calendarDaysAndOffsetsRespectLeapYearsAndTheFourDigitWireRange() {
        assertEquals(LocalDate.of(2024, 2, 29), CalendarDates.day("2024-02-29", "date"))
        for (bad in listOf("0000-01-01", "2025-02-29", "2026-04-31", "2026-4-01", "2026-01-01T00:00:00Z")) {
            assertThrows(BackupValidationException::class.java) { CalendarDates.day(bad, "date") }
        }
        assertEquals(LocalDate.of(100, 1, 1), CalendarDates.plus(LocalDate.of(99, 12, 31), 1))
        assertEquals(LocalDate.of(2024, 2, 29), CalendarDates.plus(LocalDate.of(2024, 3, 1), -1))
        assertNull(CalendarDates.plus(LocalDate.of(1, 1, 1), -1))
        assertNull(CalendarDates.plus(LocalDate.of(9999, 12, 31), 1))
        assertNull(CalendarDates.plus(draft.date, Long.MAX_VALUE))
    }

    @Test fun legacyLocalNoonAndExplicitOffsetsAreDistinctAndCanonical() {
        fun utc(text: String, legacy: Boolean = false) = wireInstant(CalendarDates.instant(text, "date", legacy, jakarta))
        assertEquals("2026-03-15T05:00:00.000Z", utc("2026-03-15", true))
        assertEquals("2026-03-14T20:30:00.000Z", utc("2026-03-15T03:30:00+07:00"))
        assertEquals("2026-03-14T20:30:00.010Z", utc("2026-03-15T10:30:00.01+14:00"))
        assertEquals("0001-01-01T00:00:00.000Z", utc("0001-01-01T14:00:00+14:00"))
        assertEquals("9999-12-31T23:59:59.999Z", utc("9999-12-31T09:59:59.999-14:00"))
        for (bad in listOf(
            "2026-03-15", "2026-03-15T10:30:00", "2026-03-15T10:30:00+14:01", "2026-03-15T10:30:00-15:00",
            "2026-03-15T10:30:00.1234Z", "2026-03-15T24:00:00Z", "2026-03-15T23:59:60Z", "2026-02-29T00:00:00Z",
            "0001-01-01T00:00:00+14:00", "9999-12-31T23:59:59-14:00",
        )) assertThrows(BackupValidationException::class.java) { utc(bad) }
        assertThrows(BackupValidationException::class.java) { wireInstant(now) }
    }

    @Test fun newEntriesUseTodayInTheSuppliedZoneAndTruncateWithoutCrossingMidnight() {
        assertEquals(Instant.parse("2026-02-28T17:00:00.987Z"), CalendarDates.manual(draft, null, now, jakarta))
        assertThrows(BackupValidationException::class.java) { CalendarDates.manual(draft, null, now, ZoneOffset.UTC) }
        val yesterday = draft.copy(date = LocalDate.of(2026, 2, 28))
        assertEquals(Instant.parse("2026-02-27T17:00:00.987Z"), CalendarDates.manual(yesterday, null, now, jakarta))
        val last = Instant.parse("2026-02-28T16:59:59.999999999Z")
        assertEquals(Instant.parse("2026-02-28T16:59:59.999Z"), CalendarDates.manual(yesterday, null, last, jakarta))
    }

    @Test fun unchangedImportedFutureDayIsEditableButAnotherFutureDayIsNot() {
        val retained = draft.copy(date = LocalDate.of(2026, 3, 15), amount = 20_000)
        assertEquals(original.date, CalendarDates.manual(retained, original, now, jakarta))
        assertThrows(BackupValidationException::class.java) { CalendarDates.manual(retained, null, now, jakarta) }
        assertThrows(BackupValidationException::class.java) {
            CalendarDates.manual(retained.copy(date = retained.date.minusDays(1)), original, now, jakarta)
        }
        assertEquals(Instant.parse("2026-03-01T03:30:04.005Z"), CalendarDates.manual(draft, original, now, jakarta))
    }

    @Test fun editsPreserveTheLocalClockAcrossDstAndTheExactOccurrenceOfAnOverlappingHour() {
        val summer = original.copy(date = Instant.parse("2026-07-01T13:05:06.789Z"))
        val later = Instant.parse("2026-12-02T17:00:00Z")
        assertEquals(Instant.parse("2026-03-01T14:05:06.789Z"), CalendarDates.manual(draft, summer, later, newYork))
        val repeated = Instant.parse("2026-11-01T06:30:00Z")
        val day = draft.copy(date = LocalDate.of(2026, 11, 1))
        assertEquals(repeated, CalendarDates.manual(day, null, repeated, newYork))
        assertEquals(repeated, CalendarDates.manual(day, original.copy(date = repeated), later, newYork))
    }

    @Test fun missingCalendarDaysAndUtcUnderflowAreNotSilentlyShifted() {
        val apia = ZoneId.of("Pacific/Apia")
        assertThrows(BackupValidationException::class.java) { CalendarDates.instant("2011-12-30", "date", true, apia) }
        assertThrows(BackupValidationException::class.java) {
            CalendarDates.manual(draft.copy(date = LocalDate.of(2011, 12, 30)), null, now, apia)
        }
        assertThrows(BackupValidationException::class.java) {
            CalendarDates.manual(draft.copy(date = LocalDate.of(1, 1, 1)), null, now, ZoneOffset.ofHours(7))
        }
    }
}
