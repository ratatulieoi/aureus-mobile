package com.aureus.moneytracking.migration

import com.aureus.moneytracking.contract.DEFAULT_ACCOUNT_ID
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.MigrationNotice
import com.aureus.moneytracking.contract.MoneyAccount
import com.aureus.moneytracking.contract.ThemeMode
import com.aureus.moneytracking.domain.*
import java.time.ZoneId
import kotlinx.serialization.json.*

internal data class MigrationCandidate(
    val source: String,
    val snapshot: LedgerSnapshot,
    val notices: List<MigrationNotice>,
)

internal object LegacyMigration {
    private val ledgerKeys = (6 downTo 3).associateBy { "aureusLedgerV$it" }

    fun prepare(values: Map<String, String>, zone: ZoneId): MigrationCandidate {
        // A missing ledger permits mirrors. An unreadable or newer ledger never does.
        if (values.keys.any { it.startsWith("aureusLedgerV") && it !in ledgerKeys }) {
            invalid("aureusLedger", "versi data tidak didukung. Arsip tetap disimpan.")
        }
        val source = ledgerKeys.keys.firstOrNull { it in values } ?: when {
            "transactions" in values || "subscriptions" in values -> "legacy-arrays"
            else -> "empty"
        }
        val version = ledgerKeys[source]
        val root = if (version != null) {
            FinancialJson.parse(values.getValue(source)).obj(source)
        } else buildJsonObject {
            put("version", 3)
            for (key in listOf("transactions", "subscriptions")) {
                put(key, values[key]?.let(FinancialJson::parse) ?: JsonArray(emptyList()))
            }
        }
        val theme = when (values["theme"]) {
            "dark" -> ThemeMode.DARK
            "light" -> ThemeMode.LIGHT
            else -> ThemeMode.SYSTEM
        }
        val decoder = LedgerJson(true, zone)
        val decoded = decoder.ledger(root, version ?: 3).copy(theme = theme)
        val snapshot = if (values.isEmpty()) decoded.copy(
            accounts = immutable(listOf(MoneyAccount(DEFAULT_ACCOUNT_ID, "Tunai"))),
            categories = Categories.starter(),
        ) else decoded
        return MigrationCandidate(source, snapshot, immutable(decoder.notices))
    }
}
