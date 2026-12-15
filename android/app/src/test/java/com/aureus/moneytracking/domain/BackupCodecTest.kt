package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class BackupCodecTest {
    private val at = Instant.parse("2026-03-15T03:00:00Z")
    private val transaction = """{"id":"tx-1","type":"expense","amount":12500,"category":"Tagihan","description":"Listrik","accountId":"main","toAccountId":null,"fee":0,"date":"2026-03-15T03:00:00.000Z"}"""
    private val subscription = """{"id":"sub-1","name":"Streaming","amount":50000,"startDate":"2026-01-01","cycleDays":30,"nextPaymentDate":"2026-04-01","color":"biru","accountId":"main"}"""
    private val rule = """{"id":"note-1","title":"Streaming","message":"Tagihan Rp {amount}","daysBefore":3,"time":"08:00","subscriptionIds":["sub-1"]}"""
    private val settings = """
        "accountCount":1,"accounts":[{"id":"main","name":"Tunai","openingBalance":0}],
        "templateCount":0,"templates":[],"budgetCount":0,"budgets":[],"monthStartDay":1,"theme":"system"
    """
    private val backup = """{
        "version":"7.0","exportDate":"2026-03-15T00:00:00.000Z",
        "transactionCount":1,"transactions":[$transaction],
        "subscriptionCount":1,"subscriptions":[$subscription],
        "categories":{"income":["Hadiah"],"expense":["Kopi"]},
        "notificationCount":1,"notifications":[$rule],"notificationPreferences":{"enabled":true},
        $settings
    }"""

    private fun rejects(text: String) {
        assertThrows(BackupValidationException::class.java) { BackupCodec.decode(text) }
    }

    @Test fun rejectsBadSyntaxCountsIdsDatesAndInexactAmountsWithoutRounding() {
        val text = backup
        for (token in listOf("0", "-1", "999999999999999.01", "1000000000000000", "1e-1", "\"12.500\"", "\"12x\"", "012500", "+12500", "1.", "NaN", "true", "\" 012500 \"")) {
            rejects(text.replace("12500", token))
        }
        for (token in listOf("12500.0", "1.25e4")) {
            assertEquals(12500L, BackupCodec.decode(text.replace("12500", token)).snapshot.transactions.single().amount)
        }
        rejects(text.replace("\"7.0\"", "7"))
        rejects(text.replace("7.0\"", "8.0\""))
        rejects(text.replace("00:00:00.000Z", "00:00:00Z"))
        rejects(text.replace("03:00:00.000Z", "03:00:00.0001Z"))
        rejects(text.replace("2026-04-01", "2026-02-30"))
        rejects(text.replace("2026-04-01", "2026-04-01T00:00:00.000Z"))
        rejects(text.replace("\"enabled\":true", "\"enabled\":\"true\""))
        rejects(text.replace("\"amount\":12500", "\"amount\":1,\"a\\u006dount\":12500"))
        rejects(text.replace("\"amount\":12500", "\"amount\":12500,\"unknown\":1"))
        rejects(text.replace("Listrik", "a\nb"))
        rejects(text.replace("\"id\":\"tx-1\",", ""))
        rejects(text.replace("\"tx-1\"", "\"bad id\""))
        rejects(text.replace("\"Kopi\"", "\"Kopi\",\"KOPI\""))
        rejects(text.replace("\"subscriptionCount\":1,", ""))
        rejects(text.replace("\"notificationCount\":1", "\"notificationCount\":0"))
        rejects(text.replace("\"transactionCount\":1", "\"transactionCount\":2").replace(transaction, "$transaction,$transaction"))
        rejects(text.replace("\"subscriptionCount\":1", "\"subscriptionCount\":2").replace(subscription, "$subscription,$subscription"))
        rejects(text.replace("\"notificationCount\":1", "\"notificationCount\":2").replace(rule, "$rule,$rule"))
        rejects(text.dropLast(1) + ",}")
        rejects(text + "{}")
    }

    private fun complete(): LedgerSnapshot {
        val base = BackupCodec.decode(backup).snapshot
        val transfer = Transaction("move", TransactionType.TRANSFER, MAX_AMOUNT, TRANSFER_CATEGORY, "Dana ☕", at, "bank", "main", 2500)
        return base.copy(
            transactions = listOf(transfer) + base.transactions,
            subscriptions = listOf(base.subscriptions.single().copy(accountId = "bank", amount = 0)),
            accounts = listOf(MoneyAccount("bank", "Bank", -MAX_AMOUNT), MoneyAccount("main", "Tunai", 4000)),
            templates = listOf(
                TransactionTemplate("saved", transfer.type, transfer.amount, requireNotNull(transfer.category), transfer.description, "bank", "main", 2500),
                TransactionTemplate("removed", TransactionType.INCOME, 100, "Sudah dihapus", "Tip"),
            ),
            budgets = listOf(CategoryBudget("Kopi", 100000), CategoryBudget(TRANSFER_FEE_CATEGORY, 4000)),
            monthStartDay = 31, theme = ThemeMode.DARK,
        )
    }

    @Test fun nativeSevenAndBackupSevenRoundTripAllFieldsButUseDifferentEnvelopes() {
        val data = complete()
        val encoded = BackupCodec.encode(data, at.plusNanos(123456789))
        val backup = FinancialJson.parse(encoded).jsonObject
        assertEquals(JsonPrimitive("7.0"), backup["version"])
        assertEquals(JsonPrimitive("2026-03-15T03:00:00.123Z"), backup["exportDate"])
        assertEquals(JsonPrimitive("dark"), backup["theme"])
        assertEquals(JsonPrimitive("transfer"), backup.getValue("transactions").jsonArray.first().jsonObject["type"])
        assertEquals(JsonNull, backup.getValue("transactions").jsonArray.last().jsonObject["toAccountId"])
        assertEquals(data, BackupCodec.decode(encoded).snapshot)
        val native = FinancialJson.ledger(data)
        assertEquals(JsonPrimitive(7), native["version"])
        assertFalse("exportDate" in native)
        assertFalse(native.keys.any { it.endsWith("Count") })
        assertEquals(data, LedgerJson.ledger(FinancialJson.parse(FinancialJson.stringify(native)).jsonObject))
        assertTrue(BackupCodec.decode(encoded).warnings.any { it.contains("mengganti seluruh data") })
        rejects(native.toString())
        assertThrows(BackupValidationException::class.java) { LedgerJson.ledger(backup) }
    }

    @Test fun rejectsInconsistentV7CountsReferencesAndTransfersOnBothImportAndExport() {
        val data = complete()
        val text = BackupCodec.encode(data, at)
        val root = FinancialJson.parse(text).jsonObject
        for (key in listOf("transactionCount", "subscriptionCount", "notificationCount", "accountCount", "templateCount", "budgetCount")) {
            rejects(JsonObject(root - key).toString())
            rejects(JsonObject(root + (key to JsonPrimitive(0))).toString())
        }
        for (key in listOf("theme", "accounts", "templates", "monthStartDay", "budgets")) rejects(JsonObject(root - key).toString())
        rejects(JsonObject(root + ("nativeSchemaVersion" to JsonPrimitive(2))).toString())
        rejects(text.replace("\"dark\"", "\"DARK\""))
        rejects(text.replace("\"toAccountId\":null,", ""))
        rejects(text.replace("\"date\":\"2026-03-15T03:00:00.000Z\"", "\"date\":\"2026-03-15T03:00:00Z\""))
        for (bad in listOf(
            data.copy(accounts = data.accounts.drop(1)),
            data.copy(templates = listOf(data.templates.first().copy(toAccountId = "bank"))),
            data.copy(templates = listOf(data.templates.last().copy(fee = 1))),
            data.copy(transactions = listOf(data.transactions.first().copy(fee = -1))),
            data.copy(transactions = listOf(data.transactions.first().copy(toAccountId = "missing"))),
            data.copy(subscriptions = listOf(data.subscriptions.single().copy(accountId = "missing"))),
            data.copy(notifications = listOf(data.notifications.single().copy(subscriptionIds = listOf("gone")))),
            data.copy(budgets = listOf(CategoryBudget("gone", 1))),
            data.copy(monthStartDay = 32),
        )) {
            assertThrows(BackupValidationException::class.java) { BackupCodec.encode(bad, at) }
            val altered = FinancialJson.ledger(bad) - "version"
            val counts = mapOf("transactionCount" to JsonPrimitive(bad.transactions.size), "accountCount" to JsonPrimitive(bad.accounts.size),
                "templateCount" to JsonPrimitive(bad.templates.size), "budgetCount" to JsonPrimitive(bad.budgets.size))
            rejects(JsonObject(root + altered + counts).toString())
        }
    }

    @Test fun importsBeyondTheFormerFiveMiBAndCollectionLimitsWithoutTruncation() {
        val text = buildString {
            append("""{"version":"7.0",$settings,"exportDate":"2026-03-15T00:00:00.000Z","transactionCount":50001,"transactions":[""")
            repeat(50_001) { index ->
                if (index != 0) append(',')
                append(transaction.replace("tx-1", "tx-$index"))
            }
            append("""],"subscriptionCount":5001,"subscriptions":[""")
            repeat(5_001) { index ->
                if (index != 0) append(',')
                append(subscription.replace("sub-1", "sub-$index"))
            }
            append("""],"notificationCount":5001,"notifications":[""")
            repeat(5_001) { index ->
                if (index != 0) append(',')
                append(rule.replace("note-1", "note-$index").replace("sub-1", "sub-$index"))
            }
            append("""],"notificationPreferences":{"enabled":true},"categories":{"income":[],"expense":[]}}""")
        }
        assertTrue(text.length > 5 * 1024 * 1024)
        val data = BackupCodec.decode(text).snapshot
        assertEquals(50_001, data.transactions.size)
        assertEquals("tx-50000", data.transactions.last().id)
        assertEquals(5_001, data.subscriptions.size)
        assertEquals(5_001, data.notifications.size)
        assertEquals(listOf("sub-5000"), data.notifications.last().subscriptionIds)
    }

    @Test fun escapedKeysAndUtf16DataSurviveTheUtf8FileBoundary() {
        val lone = "a\uD800b"
        val original = JsonPrimitive("Teks ☕ \uD83D\uDCB0 $lone")
        val bytes = FinancialJson.stringify(original).toByteArray(Charsets.UTF_8)
        assertEquals(original, FinancialJson.parse(String(bytes, Charsets.UTF_8)))
        assertEquals(BackupCodec.decode(backup), BackupCodec.decode(backup.replace("amount\":12500", "a\\u006dount\":12500")))
    }
}
