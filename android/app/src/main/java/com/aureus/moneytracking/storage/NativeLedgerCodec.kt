package com.aureus.moneytracking.storage

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import java.security.MessageDigest
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.serialization.json.*

internal data class MigrationMetadata(val sourceKey: String, val archiveSha256: String?)

/** A missing generation is only valid while opening schema 1. */
internal data class NativeLedger(
    val snapshot: LedgerSnapshot,
    val migration: MigrationMetadata,
    val generation: String? = UUID.randomUUID().toString(),
)

internal fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this)
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

internal object NativeLedgerCodec {
    private const val SCHEMA = 2
    private val sources = setOf("aureusLedgerV6", "aureusLedgerV5", "aureusLedgerV4", "aureusLedgerV3", "legacy-arrays", "empty")
    private val oldVersions = setOf("2.0", "3.0", "4.0", "5.0", "6.0")

    fun supportsBackup(version: String): Boolean = version == BACKUP_VERSION || version in oldVersions

    fun encode(value: NativeLedger): String {
        val body = buildJsonObject {
            put("nativeSchemaVersion", SCHEMA)
            put("generation", checkNotNull(value.generation))
            put("ledger", FinancialJson.ledger(value.snapshot))
            putJsonObject("migration") {
                put("complete", true)
                put("sourceKey", value.migration.sourceKey)
                put("archiveSha256", value.migration.archiveSha256?.let { JsonPrimitive(it) } ?: JsonNull)
            }
        }
        return FinancialJson.stringify(buildJsonObject {
            body.forEach { (key, field) -> put(key, field) }
            put("sha256", checksum(body))
        })
    }

    private fun checksum(body: JsonObject) = FinancialJson.stringify(body).toByteArray().sha256()

    fun decode(text: String): NativeLedger {
        val root = FinancialJson.parse(text).obj("native")
        val schema = integer(root.required("nativeSchemaVersion", "native"), "native.nativeSchemaVersion", 1, SCHEMA.toLong()).toInt()
        val fields = setOf("nativeSchemaVersion", "ledger", "migration")
        root.only(if (schema == 1) fields else fields + setOf("generation", "sha256"), "native")
        val generation = if (schema == 1) null else {
            val digest = root.required("sha256", "native").text("native.sha256")
            if (checksum(JsonObject(root - "sha256")) != digest) invalid("native", "integritas penyimpanan tidak sesuai")
            val id = root.required("generation", "native").text("native.generation")
            if (id.length != 36 || runCatching { UUID.fromString(id).toString() }.getOrNull() != id) {
                invalid("native.generation", "pengenal penyimpanan tidak valid")
            }
            id
        }
        val ledger = root.required("ledger", "native").obj("native.ledger")
        val version = if (schema == 1) 6 else LEDGER_VERSION
        if (ledger["version"] != JsonPrimitive(version)) invalid("native.ledger.version", "versi ledger tidak didukung")
        val snapshot = LedgerJson(false, ZoneOffset.UTC).ledger(ledger, version)
        if (schema == SCHEMA && FinancialJson.ledger(snapshot) != ledger) {
            invalid("native.ledger", "penyimpanan memerlukan perubahan data")
        }
        val metadata = root.required("migration", "native").obj("native.migration")
        metadata.only(setOf("complete", "sourceKey", "archiveSha256"), "native.migration")
        if (metadata["complete"] != JsonPrimitive(true)) invalid("native.migration", "komit migrasi belum lengkap")
        val source = metadata.required("sourceKey", "native.migration").text("native.migration.sourceKey")
        val backup = source.startsWith("backup:") && source.removePrefix("backup:").let {
            if (schema == 1) it in oldVersions else supportsBackup(it)
        }
        if (!backup && source !in sources) invalid("native.migration", "sumber penyimpanan tidak didukung")
        val raw = metadata.required("archiveSha256", "native.migration")
        val digest = if (raw == JsonNull) null else raw.text("native.migration.archiveSha256")
        if (digest == null && !backup || digest != null && !Regex("[0-9a-f]{64}").matches(digest)) {
            invalid("native.migration", "pengenal arsip tidak valid")
        }
        return NativeLedger(snapshot, MigrationMetadata(source, digest), generation)
    }
}
