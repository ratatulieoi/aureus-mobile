package com.aureus.moneytracking.migration

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class LegacyMigrationTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val tx = """{"id":"renewal_sub-1_2026-03-01","type":"expense","amount":10000,"category":"Langganan","description":"Perpanjangan: Musik","date":"2026-03-01T05:00:00.000Z"}"""
    private val sub = """{"id":"sub-1","name":"Musik","amount":10000,"startDate":"2026-01-01","cycleDays":30,"nextPaymentDate":"2026-03-31","color":"bg-green-200 text-green-800"}"""
    private val sub2 = sub.replace("sub-1", "sub-2").replace("Musik", "Film").replace("10000", "0")
    private val note = """{"id":"n1","title":"Bayar {name}","message":"Tagihan Rp {amount}","daysBefore":3,"time":"08:00","subscriptionIds":["sub-1","sub-2"]}"""
    private val old = """{"id":"old-1","title":"Musik","body":"","enabled":true,"schedule":{"kind":"subscription","subscriptionId":"sub-1","daysBefore":3,"time":"08:00"}}"""
    private val v3 = """{"version":3,"transactions":[$tx],"subscriptions":[$sub2,$sub]}"""
    private val v4 = v3.replace("\"version\":3", "\"version\":4").dropLast(1) + """, "categories":{"income":["Bonus"],"expense":["Fuji","Kopi"]}}"""
    private val v6 = v4.replace("\"version\":4", "\"version\":6").dropLast(1) + """, "notifications":[$note],"notificationPreferences":{"enabled":true}}"""
    private val v5 = v6.replace("\"version\":6", "\"version\":5").replace(note, old)

    @Test fun v6WinsOverMirrorsAndPreservesOrderCheckpointsColorsThemeAndPreference() {
        val records = v6.replace(note, "$note,${note.replace("n1", "n2")}")
        val values = mapOf(
            "aureusLedgerV6" to records, "aureusLedgerV5" to "broken", "transactions" to "[]", "subscriptions" to "broken",
            "theme" to "dark", "unrelated" to "untouched",
        )
        val candidate = LegacyMigration.prepare(values, zone)
        assertEquals("aureusLedgerV6", candidate.source)
        assertTrue(candidate.notices.isEmpty())
        val data = candidate.snapshot
        assertEquals(ThemeMode.DARK, data.theme)
        assertEquals(listOf("sub-2", "sub-1"), data.subscriptions.map { it.id })
        assertEquals(0L, data.subscriptions.first().amount)
        assertEquals(LocalDate.parse("2026-03-31"), data.subscriptions.last().nextPaymentDate)
        assertEquals("bg-green-200 text-green-800", data.subscriptions.last().color)
        assertEquals("renewal_sub-1_2026-03-01", data.transactions.single().id)
        assertEquals(listOf("n1", "n2"), data.notifications.map { it.id })
        assertEquals(listOf("sub-1", "sub-2"), data.notifications.first().subscriptionIds)
        assertTrue(data.notificationPreferences.enabled)
        assertEquals(listOf("Fuji", "Kopi"), data.categories.expense)
        assertEquals(data, BackupCodec.decode(BackupCodec.encode(data, Instant.EPOCH)).snapshot)
        val nativeSix = LedgerJson(false, zone).ledger(FinancialJson.parse(records).jsonObject, 6)
        assertEquals(data.copy(theme = ThemeMode.SYSTEM), nativeSix)
    }

    @Test fun earlierWebLedgersAndIsolatedMirrorsKeepTheOriginalSourceNames() {
        for ((version, json) in listOf(3 to v3, 4 to v4)) {
            val source = "aureusLedgerV$version"
            val candidate = LegacyMigration.prepare(mapOf(source to json, "theme" to "light"), zone)
            assertEquals(source, candidate.source)
            assertEquals(ThemeMode.LIGHT, candidate.snapshot.theme)
            assertFalse(candidate.snapshot.notificationPreferences.enabled)
            assertTrue(candidate.snapshot.notifications.isEmpty())
            assertEquals(if (version == 3) Categories.defaults().expense else listOf("Fuji", "Kopi"), candidate.snapshot.categories.expense)
        }
        val justSubs = LegacyMigration.prepare(mapOf("subscriptions" to "[$sub]"), zone)
        assertEquals("legacy-arrays", justSubs.source)
        assertTrue(justSubs.snapshot.transactions.isEmpty())
        assertEquals("sub-1", justSubs.snapshot.subscriptions.single().id)
        val empty = LegacyMigration.prepare(mapOf("theme" to "unknown"), zone)
        assertEquals("empty", empty.source)
        assertEquals(ThemeMode.SYSTEM, empty.snapshot.theme)
        assertEquals(listOf(MoneyAccount("main", "Utama")), empty.snapshot.accounts)
    }

    @Test fun legacyConversionsNeedReviewAndDoNotShiftSubscriptionDays() {
        val transaction = tx.replace("Langganan", "Hashihan").replace("10000", "\"010000\"").replace("T05:00:00.000Z", "")
        val subscription = sub.replace("2026-03-31", "2026-03-31T23:00:00.000Z").replace("bg-green-200 text-green-800", "token-lama")
        val candidate = LegacyMigration.prepare(mapOf("transactions" to "[$transaction]", "subscriptions" to "[$subscription]"), zone)
        assertEquals("legacy-arrays", candidate.source)
        val record = candidate.snapshot.transactions.single()
        assertEquals(10000L, record.amount)
        assertEquals("Tagihan", record.category)
        assertEquals(Instant.parse("2026-03-01T05:00:00Z"), record.date)
        assertEquals(LocalDate.parse("2026-03-31"), candidate.snapshot.subscriptions.single().nextPaymentDate)
        assertEquals("token-lama", candidate.snapshot.subscriptions.single().color)
        assertEquals(setOf("ledger.transactions[0].amount", "ledger.transactions[0].category", "ledger.transactions[0].date",
            "ledger.subscriptions[0].nextPaymentDate"), candidate.notices.map { it.path }.toSet())
    }

    @Test fun v5ConsolidationAccountsForEveryInputRuleButCannotDropStandaloneRules() {
        val second = old.replace("old-1", "old-2").replace("sub-1", "sub-2").replace("Musik", "Film")
        val data = v5.replace(old, "$old,$second")
        val candidate = LegacyMigration.prepare(mapOf("aureusLedgerV5" to data), zone)
        assertEquals("aureusLedgerV5", candidate.source)
        val migrated = candidate.snapshot.notifications.single()
        assertEquals("old-1", migrated.id)
        assertEquals("Musik", migrated.title)
        assertEquals(listOf("sub-1", "sub-2"), migrated.subscriptionIds)
        assertTrue(candidate.snapshot.notificationPreferences.enabled)
        assertEquals(listOf("ledger.notifications[0]", "ledger.notifications[1]"), candidate.notices.map { it.path })
        assertTrue(candidate.notices.last().message.contains("old-1"))
        for (bad in listOf(
            old.replace("\"subscription\"", "\"once\""), old.replace("sub-1", "gone"), old.replace("true", "false"),
            old.replace("08:00", "24:00"), old.replace("\"id\":\"old-1\",", ""), "$old,$old",
        )) {
            assertThrows(BackupValidationException::class.java) {
                LegacyMigration.prepare(mapOf("aureusLedgerV5" to v5.replace(old, bad), "aureusLedgerV4" to v4), zone)
            }
        }
    }

    @Test fun earlierV6RulesWithoutTemplatesAreVisibleInReview() {
        val text = v6.replace("\"title\":\"Bayar {name}\",\"message\":\"Tagihan Rp {amount}\",", "")
        val candidate = LegacyMigration.prepare(mapOf("aureusLedgerV6" to text), zone)
        assertEquals("Pengingat {name}", candidate.snapshot.notifications.single().title)
        assertEquals(2, candidate.notices.size)
        assertThrows(BackupValidationException::class.java) { LedgerJson(false, zone).ledger(FinancialJson.parse(text).jsonObject, 6) }
    }

    @Test fun malformedAuthoritativeDataNeverFallsBackOrLosesARecord() {
        val stale = mapOf("aureusLedgerV4" to v4, "transactions" to "[]", "subscriptions" to "[]")
        for (bad in listOf(
            "", "null", "{bad", v5, v6.replace("\"version\":6", "\"version\":\"6.0\""),
            v6.replace("\"amount\":10000", "\"amount\":1.01"), v6.replace("2026-03-31", "2026-03-31bad"),
            v6.replace("\"id\":\"n1\",", ""), v6.replace("\"id\":\"sub-1\"", "\"id\":\"sub-2\""),
            v6.replace(tx, "$tx,$tx"), v6.replace(note, "$note,$note"), v6.replace("\"Fuji\"", "\"KOPI\""),
            v6.replace("[\"sub-1\",\"sub-2\"]", "[\"sub-1\",\"sub-1\"]"),
            v6.replace("[\"sub-1\",\"sub-2\"]", "[\"missing\"]"),
            v6.replace("\"enabled\":true", "\"enabled\":true,\"extra\":1"),
            v6.replace("\"version\":6", "\"version\":6,\"otherAccount\":{}"),
        )) {
            assertThrows(BackupValidationException::class.java) {
                LegacyMigration.prepare(stale + ("aureusLedgerV6" to bad), zone)
            }
        }
        assertThrows(BackupValidationException::class.java) { LegacyMigration.prepare(stale + ("aureusLedgerV7" to "{}"), zone) }
        assertThrows(BackupValidationException::class.java) { LegacyMigration.prepare(mapOf("transactions" to "null"), zone) }
        assertThrows(BackupValidationException::class.java) { LegacyMigration.prepare(mapOf("subscriptions" to "{bad"), zone) }
    }
}
