package com.aureus.moneytracking.migration

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aureus.moneytracking.MainActivity
import com.aureus.moneytracking.ScreenshotEvidence
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Only scripts/upgrade/run.sh installs the v2.5.6 WebView fixture before these two separate runs. */
@RunWith(AndroidJUnit4::class)
class LegacyUpgradeTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(app.noBackupFilesDir, "aureus")
    private val ledger = File(directory, "ledger.json")
    private val archive = File(directory, "legacy-archive.json")

    @Test
    fun firstLaunch() {
        assertFalse("The native ledger must not predate the upgrade", ledger.exists())
        assertFalse("The profile must not have been captured yet", archive.exists())
        launchAndVerify()
    }

    @Test
    fun coldStart() {
        // Read before launching. A new migration must not pass by recreating either file.
        val saved = ledger.readBytes()
        val original = archive.readBytes()
        launchAndVerify()
        assertArrayEquals(saved, ledger.readBytes())
        assertArrayEquals(original, archive.readBytes())
    }

    private fun launchAndVerify() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // This canonical v6 fixture has no normalization notices, so it must open without a gate.
            ui.waitUntil("Migrated expense categories", 120_000L) {
                ui.onAllNodesWithText("Kopi & Roti").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText("Kopi & Roti").assertIsDisplayed()
            ui.waitForIdle()
            ScreenshotEvidence.capture(InstrumentationRegistry.getInstrumentation(),
                File(checkNotNull(app.getExternalFilesDir(null)), "evidence"), "upgrade-home")
            ui.onNodeWithContentDescription("Pengaturan").assertIsDisplayed().performClick()
            ui.onNode(hasText("Tema") and hasText("Gelap")).assertIsDisplayed()
            ui.onNode(hasText("Pengingat langganan") and hasText("2 aturan pengingat")).assertIsDisplayed()
            ui.onNodeWithText("Akun").performClick()
            ui.onNode(hasText("Utama") and hasText("Rp4.320.917.765")).assertIsDisplayed()
            ui.waitForIdle()
            ScreenshotEvidence.capture(InstrumentationRegistry.getInstrumentation(),
                File(checkNotNull(app.getExternalFilesDir(null)), "evidence"), "upgrade-accounts")
            verifyFiles()
        }
    }

    private fun verifyFiles() {
        val envelope = Json.parseToJsonElement(archive.readText()).jsonObject
        val payload = envelope.getValue("payload").jsonPrimitive.content
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals(JsonPrimitive(digest), envelope["payloadSha256"])
        val source = Json.parseToJsonElement(payload).jsonObject
        assertEquals(JsonPrimitive("https://localhost"), source["origin"])
        val values = source.getValue("values").jsonArray.associate { entry ->
            val pair = entry.jsonArray
            pair[0].jsonPrimitive.content to pair[1].jsonPrimitive.content
        }
        assertEquals("dark", values["theme"])
        assertEquals("expense", values["transactionTableFilter"])
        assertEquals(legacy, Json.parseToJsonElement(values.getValue("aureusLedgerV6")))
        for (key in listOf("transactions", "subscriptions")) {
            assertEquals(legacy[key], Json.parseToJsonElement(values.getValue(key)))
        }

        val native = Json.parseToJsonElement(ledger.readText()).jsonObject
        val migration = native.getValue("migration").jsonObject
        assertEquals(JsonPrimitive(true), migration["complete"])
        assertEquals(JsonPrimitive("aureusLedgerV6"), migration["sourceKey"])
        assertEquals(JsonPrimitive(digest), migration["archiveSha256"])
        val expected = buildJsonObject {
            put("version", 7)
            for (key in listOf("categories", "notifications", "notificationPreferences")) put(key, legacy.getValue(key))
            for (key in listOf("transactions", "subscriptions")) putJsonArray(key) {
                for (row in legacy.getValue(key).jsonArray) addJsonObject {
                    row.jsonObject.forEach { (field, value) -> put(field, value) }
                    put("accountId", "main")
                    if (key == "transactions") {
                        put("toAccountId", JsonNull)
                        put("fee", 0)
                    }
                }
            }
            putJsonArray("accounts") { addJsonObject { put("id", "main"); put("name", "Utama"); put("openingBalance", 0) } }
            putJsonArray("templates") {}
            putJsonArray("budgets") {}
            put("monthStartDay", 1)
            put("theme", "dark")
        }
        assertEquals(expected, native["ledger"])
    }

    // Independent of the native decoder. Keep array order and exact instants from scripts/upgrade/fixture.json.
    private val legacy = Json.parseToJsonElement("""
        {
          "version": 6,
          "transactions": [
            {"id":"tx_coffee","type":"expense","amount":18500,"category":"Kopi & Roti","description":"Kopi susu di kafe Senja","date":"2025-01-31T17:15:03.456Z"},
            {"id":"tx_salary","type":"income","amount":4321098765,"category":"Honor proyek","description":"Pelunasan proyek taman","date":"2025-01-31T16:59:59.999Z"},
            {"id":"tx_ferry","type":"expense","amount":37500,"category":"Kapal","description":"Tiket pulang","date":"2024-03-01T02:30:00.000Z"},
            {"id":"renewal_sub_library_2024-02-29","type":"expense","amount":125000,"category":"Langganan","description":"Perpanjangan: Perpustakaan","date":"2024-02-29T05:00:00.000Z"}
          ],
          "subscriptions": [
            {"id":"sub_library","name":"Perpustakaan","amount":125000,"startDate":"2004-02-29","cycleDays":7305,"nextPaymentDate":"2044-02-29","color":"bg-blue-200 text-blue-800"},
            {"id":"sub_archive","name":"Arsip gratis","amount":0,"startDate":"2024-05-31","cycleDays":5844,"nextPaymentDate":"2040-05-31","color":"bg-red-200 text-red-800"}
          ],
          "categories": {"expense":["Kopi & Roti","Tagihan","Transportasi"],"income":["Honor proyek","Gaji"]},
          "notifications": [
            {"id":"note_shared","title":"Ingat {name}","message":"Bayar Rp {amount} untuk {name} {due}.","daysBefore":3,"time":"07:05","subscriptionIds":["sub_archive","sub_library"]},
            {"id":"note_due","title":"Jatuh tempo {name}","message":"Periksa tagihan {name}.","daysBefore":0,"time":"19:45","subscriptionIds":["sub_library"]}
          ],
          "notificationPreferences": {"enabled":true}
        }
    """).jsonObject
}
