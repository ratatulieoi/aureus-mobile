package com.aureus.moneytracking.storage

import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.domain.*
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.json.*

internal data class NativeLedger(
    val snapshot: LedgerSnapshot,
    val generation: String = UUID.randomUUID().toString(),
)

internal fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this)
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

internal object NativeLedgerCodec {
    private const val SCHEMA = 2

    fun encode(value: NativeLedger): String {
        val body = buildJsonObject {
            put("nativeSchemaVersion", SCHEMA)
            put("generation", value.generation)
            put("ledger", FinancialJson.ledger(value.snapshot))
        }
        return FinancialJson.stringify(buildJsonObject {
            body.forEach { (key, field) -> put(key, field) }
            put("sha256", checksum(body))
        })
    }

    private fun checksum(body: JsonObject) = FinancialJson.stringify(body).toByteArray().sha256()

    fun decode(text: String): NativeLedger {
        val root = FinancialJson.parse(text).obj("native")
        if (root["nativeSchemaVersion"] != JsonPrimitive(SCHEMA)) invalid("native", "versi penyimpanan tidak didukung")
        // Existing schema 2 files can include extra metadata covered by the same checksum.
        root.only(setOf("nativeSchemaVersion", "generation", "ledger", "sha256", "migration"), "native")
        val digest = root.required("sha256", "native").text("native.sha256")
        if (checksum(JsonObject(root - "sha256")) != digest) invalid("native", "integritas penyimpanan tidak sesuai")
        val id = root.required("generation", "native").text("native.generation")
        if (id.length != 36 || runCatching { UUID.fromString(id).toString() }.getOrNull() != id) {
            invalid("native.generation", "pengenal penyimpanan tidak valid")
        }
        val ledger = root.required("ledger", "native").obj("native.ledger")
        val snapshot = LedgerJson.ledger(ledger)
        // LedgerJson has validated the old array. All other fields must still round-trip exactly.
        val legacy = ledger.getValue("notifications").jsonArray.isNotEmpty()
        val expected = if (legacy) JsonObject(ledger + ("notifications" to JsonArray(emptyList()))) else ledger
        if (FinancialJson.ledger(snapshot) != expected) {
            invalid("native.ledger", "penyimpanan memerlukan perubahan data")
        }
        return NativeLedger(snapshot, id)
    }
}
