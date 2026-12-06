package com.aureus.moneytracking.storage

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import java.time.ZoneId
import kotlinx.serialization.json.*

internal data class MigrationMetadata(val sourceKey: String, val archiveSha256: String?)
internal data class NativeLedger(val snapshot: LedgerSnapshot, val migration: MigrationMetadata)

internal object NativeLedgerCodec {
    fun encode(value: NativeLedger): String {
        FinancialJson.validateSnapshot(value.snapshot)
        return FinancialJson.stringify(buildJsonObject {
            put("nativeSchemaVersion", 1)
            put("ledger", FinancialJson.ledger(value.snapshot))
            putJsonObject("migration") {
                put("complete", true)
                put("sourceKey", value.migration.sourceKey)
                put("archiveSha256", value.migration.archiveSha256?.let { JsonPrimitive(it) } ?: JsonNull)
            }
        })
    }

    fun decode(text: String): NativeLedger {
        val root = FinancialJson.parse(text).obj("native")
        root.only(setOf("nativeSchemaVersion", "ledger", "migration"), "native")
        if (integer(root.required("nativeSchemaVersion", "native"), "native.nativeSchemaVersion", 1, Long.MAX_VALUE) != 1L) invalid("native.nativeSchemaVersion", "versi penyimpanan tidak didukung; data tidak diubah")
        val ledger = root.required("ledger", "native").obj("native.ledger")
        ledger.only(setOf("version", "transactions", "subscriptions", "categories", "notifications", "notificationPreferences"), "native.ledger")
        if (integer(ledger.required("version", "native.ledger"), "native.ledger.version", 6, Long.MAX_VALUE) != 6L) invalid("native.ledger.version", "versi ledger tidak didukung")
        val snapshot = LedgerJson(false, ZoneId.of("UTC")).ledger(ledger, 6)
        if (FinancialJson.ledger(snapshot) != ledger) invalid("native.ledger", "penyimpanan native memerlukan normalisasi; pemulihan manual diperlukan")
        val migration = root.required("migration", "native").obj("native.migration")
        migration.only(setOf("complete", "sourceKey", "archiveSha256"), "native.migration")
        if (!migration.required("complete", "native.migration").boolean("native.migration.complete")) invalid("native.migration.complete", "komit migrasi belum lengkap")
        val source = migration.required("sourceKey", "native.migration").text("native.migration.sourceKey")
        val sources = setOf("aureusLedgerV6", "aureusLedgerV5", "aureusLedgerV4", "aureusLedgerV3", "legacy-arrays", "empty", "backup:2.0", "backup:3.0", "backup:4.0", "backup:5.0", "backup:6.0")
        if (source !in sources) invalid("native.migration.sourceKey", "sumber komit tidak didukung")
        val rawDigest = migration.required("archiveSha256", "native.migration")
        val digest = if (rawDigest == JsonNull) null else rawDigest.text("native.migration.archiveSha256").also {
            if (!Regex("[0-9a-f]{64}").matches(it)) invalid("native.migration.archiveSha256", "digest tidak valid")
        }
        if (!source.startsWith("backup:") && digest == null) invalid("native.migration.archiveSha256", "digest arsip migrasi wajib diisi")
        return NativeLedger(snapshot, MigrationMetadata(source, digest))
    }
}
