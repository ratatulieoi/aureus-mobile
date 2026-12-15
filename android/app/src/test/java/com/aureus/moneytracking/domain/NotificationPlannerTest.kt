package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPlannerTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val now = Instant.parse("2026-09-01T03:00:00Z")
    private val netflix = Subscription(
        "sub-1", "Netflix", 59_000, LocalDate.parse("2026-01-01"), 30,
        LocalDate.parse("2026-09-12"), "bg-red-200 text-red-800",
    )
    private val spotify = netflix.copy(
        id = "sub-2", name = "Spotify", amount = 54_000, nextPaymentDate = LocalDate.parse("2026-09-14"),
    )
    private val rule = AppNotification(
        "note-1", "{name} jatuh tempo", "Tagihan Rp {amount} jatuh tempo {due}.",
        7, "09:00", listOf("sub-1", "sub-2"),
    )
    private val ledger = LedgerSnapshot(
        emptyList(), listOf(netflix, spotify), CategoryCatalog(emptyList(), emptyList()),
        listOf(rule), NotificationPreferences(true),
    )

    @Test fun mergesCyclesInTimeOrderWithTheOriginalNativeIdsAndTemplates() {
        val planned = NotificationPlanner.plan(ledger, now, jakarta)
        assertEquals(64, planned.size)
        assertEquals(64, planned.map { it.id }.toSet().size)
        assertTrue(planned.all { it.id in 100_000_000..1_999_999_999 })
        assertEquals(
            listOf(
                PlannedReminder(
                    835_584_679, Instant.parse("2026-09-05T02:00:00Z"), "Netflix jatuh tempo",
                    "Tagihan Rp 59.000 jatuh tempo 7 hari lagi.", "note-1", "sub-1",
                ),
                PlannedReminder(
                    1_441_966_217, Instant.parse("2026-09-07T02:00:00Z"), "Spotify jatuh tempo",
                    "Tagihan Rp 54.000 jatuh tempo 7 hari lagi.", "note-1", "sub-2",
                ),
            ),
            planned.take(2),
        )
        assertEquals(869_139_917, planned[2].id)
        assertEquals(Instant.parse("2026-10-05T02:00:00Z"), planned[2].at)
        assertEquals(Instant.parse("2026-11-04T02:00:00Z"), planned[4].at)
        assertEquals(planned, NotificationPlanner.plan(ledger, now, jakarta))
    }

    @Test fun disabledAndUnassignedRulesDoNotScheduleOrConsumeCapacity() {
        val unassigned = rule.copy(id = "unused", subscriptionIds = emptyList())
        val disabled = ledger.copy(notificationPreferences = NotificationPreferences(false))
        assertTrue(NotificationPlanner.plan(disabled, now, jakarta).isEmpty())
        assertTrue(NotificationPlanner.plan(ledger.copy(notifications = listOf(unassigned)), now, jakarta).isEmpty())
        val rules = listOf(rule, unassigned, rule.copy(id = "b", daysBefore = 1), rule.copy(id = "c", daysBefore = 0))
        val planned = NotificationPlanner.plan(ledger.copy(notifications = rules), now, jakarta)
        assertEquals(mapOf("note-1" to 21, "b" to 21, "c" to 21), planned.groupingBy { it.notificationId }.eachCount())
        assertTrue(planned.zipWithNext().all { (a, b) -> a.at <= b.at })
    }

    @Test fun rejectsCorruptRestoredRulesBeforePlanningAnyAlarms() {
        for (bad in listOf(rule.copy(time = "12:01:59"), rule.copy(subscriptionIds = listOf("missing")))) {
            assertThrows(BackupValidationException::class.java) {
                NotificationPlanner.plan(ledger.copy(notifications = listOf(rule, bad.copy(id = "other"))), now, jakarta)
            }
        }
    }

    @Test fun theGlobalCapKeepsTheEarliest64EvenWhenMoreRulesAreAssigned() {
        val rules = (0..64).map { rule.copy(id = "note-$it", daysBefore = 0, time = if (it == 0) "23:59" else "08:00") }
        val planned = NotificationPlanner.plan(ledger.copy(notifications = rules), now, jakarta)
        assertEquals((1..64).map { "note-$it" }, planned.map { it.notificationId })
    }

    @Test fun onlyStrictlyFutureTimesCountAndLookaheadMatchesTheLegacyLimit() {
        val one = ledger.copy(notifications = listOf(rule.copy(subscriptionIds = listOf(netflix.id))))
        val at = Instant.parse("2026-09-05T02:00:00Z")
        assertEquals(at, NotificationPlanner.plan(one, at.minusMillis(1), jakarta).first().at)
        val next = NotificationPlanner.plan(one, at, jakarta)
        assertEquals(64, next.size)
        assertEquals(Instant.parse("2026-10-05T02:00:00Z"), next.first().at)
        assertEquals(835_584_679, next.first().id)
        val afterThree = NotificationPlanner.plan(one, Instant.parse("2026-11-04T02:00:00Z"), jakarta)
        assertEquals(63, afterThree.size)
        assertEquals(Instant.parse("2026-12-04T02:00:00Z"), afterThree.first().at)
        assertTrue(NotificationPlanner.plan(one, Instant.parse("2035-01-01T00:00:00Z"), jakarta).isEmpty())
    }

    @Test fun equalTimesUseSubscriptionOrderAndReplaceAllPlaceholders() {
        val daily = rule.copy(
            title = "{name} / {name}", message = "Rp {amount}, {due}. {other}",
            daysBefore = 0, time = "00:00", subscriptionIds = listOf(spotify.id, netflix.id),
        )
        val sameDay = ledger.copy(
            subscriptions = listOf(netflix.copy(amount = 0), spotify.copy(nextPaymentDate = netflix.nextPaymentDate)),
            notifications = listOf(daily),
        )
        val planned = NotificationPlanner.plan(sameDay, now, jakarta)
        assertEquals(listOf("sub-1", "sub-2"), planned.take(2).map { it.subscriptionId })
        assertEquals(Instant.parse("2026-09-11T17:00:00Z"), planned[0].at)
        assertEquals("Netflix / Netflix", planned[0].title)
        assertEquals("Rp 0, hari ini. {other}", planned[0].message)
    }

    @Test fun distinctRuleAndSubscriptionIdsWithTheSameHashGetSeparateAlarmIds() {
        // Both pairs produce the legacy hash input aa:b:c:0.
        val collision = ledger.copy(
            subscriptions = listOf(netflix.copy(id = "b:c"), spotify.copy(id = "c")),
            notifications = listOf(
                rule.copy(id = "aa", subscriptionIds = listOf("b:c")),
                rule.copy(id = "aa:b", title = "Bayar {name}", subscriptionIds = listOf("c")),
            ),
        )
        val planned = NotificationPlanner.plan(collision, now, jakarta)
        assertEquals(listOf(1_685_176_446, 1_685_176_447), planned.take(2).map { it.id })
        assertEquals(64, planned.map { it.id }.toSet().size)
    }

    @Test fun daylightGapShiftsOneReminderAndOverlapUsesTheEarlierOffset() {
        val ny = ZoneId.of("America/New_York")
        val daily = ledger.copy(
            subscriptions = listOf(netflix.copy(nextPaymentDate = LocalDate.parse("2026-03-07"), cycleDays = 1)),
            notifications = listOf(rule.copy(daysBefore = 0, time = "02:30", subscriptionIds = listOf(netflix.id))),
        )
        val spring = NotificationPlanner.plan(daily, Instant.parse("2026-03-07T00:00:00Z"), ny)
        assertEquals(
            listOf("2026-03-07T07:30:00Z", "2026-03-08T07:30:00Z", "2026-03-09T06:30:00Z"),
            spring.take(3).map { it.at.toString() },
        )
        val autumn = daily.copy(
            subscriptions = listOf(daily.subscriptions.single().copy(nextPaymentDate = LocalDate.parse("2026-11-01"))),
            notifications = listOf(daily.notifications.single().copy(time = "01:30")),
        )
        val fall = NotificationPlanner.plan(autumn, Instant.parse("2026-11-01T00:00:00Z"), ny)
        assertEquals(listOf("2026-11-01T05:30:00Z", "2026-11-02T06:30:00Z"), fall.take(2).map { it.at.toString() })
        assertEquals(Instant.parse("2026-10-31T18:30:00Z"), NotificationPlanner.plan(autumn, now, jakarta).first().at)
    }
}
