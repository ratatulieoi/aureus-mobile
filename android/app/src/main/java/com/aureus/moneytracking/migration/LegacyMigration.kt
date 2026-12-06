package com.aureus.moneytracking.migration

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import java.time.ZoneId
import kotlinx.serialization.json.*

internal data class MigrationCandidate(val source: String, val snapshot: LedgerSnapshot, val notices: List<MigrationNotice>)

internal object LegacyMigration {
    fun prepare(values: Map<String, String>, zone: ZoneId): MigrationCandidate {
        values.keys.forEach { key ->
            Regex("aureusLedgerV([0-9]+)").matchEntire(key)?.let { match ->
                val version = match.groupValues[1].toIntOrNull()
                if (version == null || version > 6) invalid(key, "ledger dari versi lebih baru tidak dapat dimigrasi; arsip tetap disimpan")
            }
        }
        val authoritative = (6 downTo 3).firstOrNull { values.containsKey("aureusLedgerV$it") }
        val source = authoritative?.let { "aureusLedgerV$it" } ?: if (values.containsKey("transactions") || values.containsKey("subscriptions")) "legacy-arrays" else "empty"
        val version = authoritative ?: 3
        val root = if (authoritative != null) {
            val record = FinancialJson.parse(values.getValue(source)).obj(source)
            if (integer(record.required("version", source), "$source.version", 3, 6) != authoritative.toLong()) invalid("$source.version", "versi tidak sesuai kunci otoritatif")
            val fields = mutableSetOf("version", "transactions", "subscriptions")
            if (version >= 4) fields += "categories"
            if (version >= 5) fields += setOf("notifications", "notificationPreferences")
            record.only(fields, source)
            record
        } else buildJsonObject {
            put("version", 3)
            put("transactions", values["transactions"]?.let { FinancialJson.parse(it) } ?: JsonArray(emptyList()))
            put("subscriptions", values["subscriptions"]?.let { FinancialJson.parse(it) } ?: JsonArray(emptyList()))
        }
        val decoder = LedgerJson(true, zone)
        val snapshot = decoder.ledger(root, version)
        FinancialJson.validateSnapshot(snapshot)
        return MigrationCandidate(source, snapshot, immutable(decoder.notices))
    }
}
