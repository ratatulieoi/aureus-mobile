package com.aureus.moneytracking.platform

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.PlannedReminder
import com.aureus.moneytracking.storage.sha256
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import org.json.JSONArray
import org.json.JSONObject

internal data class PendingReminder(val reminder: PlannedReminder, val signature: String) {
    val key = buildJsonArray {
        add(reminder.notificationId)
        add(reminder.subscriptionId)
        add(reminder.at.toEpochMilli())
    }.toString()

    // The alarm slot can survive edits. An already-dispatched broadcast must not authorize its replacement.
    fun token(generation: String): String = "$generation:$key:$signature".toByteArray().sha256()
}

internal data class ReminderState(
    val nativeHandoff: Boolean = false,
    val pending: List<PendingReminder> = emptyList(),
    // shortcut: keep 128 recent delivery keys, retain more if backward clock replay must cover older history.
    val delivered: Set<String> = emptySet(),
    val legacyDelivered: Set<String> = emptySet(),
    val backgroundFailure: Boolean = false,
    val generation: String? = null,
) {
    fun forGeneration(current: String): ReminderState = when (generation) {
        current -> this
        // The first native handoff inherits delivery evidence from the compatibility receivers.
        null -> copy(generation = current)
        else -> ReminderState(nativeHandoff = true, generation = current, backgroundFailure = backgroundFailure)
    }

    fun authorizes(entry: PendingReminder, token: String?, ready: LedgerState.Ready, now: Instant, zone: ZoneId): Boolean =
        nativeHandoff && generation == ready.generation && token == entry.token(ready.generation) &&
            entry in pending && entry.key !in delivered && entry.key !in legacyDelivered && entry.reminder.at <= now &&
            ReminderCoordinator.isCurrent(entry, ready.snapshot, zone)

    fun select(candidates: List<PendingReminder>): List<PendingReminder> {
        val used = mutableSetOf<Int>()
        return candidates.distinctBy { it.key }
            .filter { it.key !in delivered && it.key !in legacyDelivered }
            .sortedWith(compareBy<PendingReminder> { it.reminder.at }.thenBy { it.key })
            .take(64).map { entry ->
                // A carried occurrence may already own index zero of the freshly planned series.
                var id = entry.reminder.id
                while (!used.add(id)) id = if (id == 1_999_999_999) 100_000_000 else id + 1
                if (id == entry.reminder.id) entry else entry.copy(reminder = entry.reminder.copy(id = id))
            }
    }
}

internal class ReminderStateFile(context: Context) {
    private val root = context.noBackupFilesDir
    private val file = AtomicFile(File(root, "aureus/reminders.json"))

    fun read(): ReminderState {
        val base = file.baseFile
        if (!base.exists() && !File(base.path + ".bak").exists() && !File(base.path + ".new").exists()) return ReminderState()
        val json = file.openRead().bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        require(json.getInt("version") == 1) { "Versi antrean pengingat tidak didukung." }
        val pending = json.getJSONArray("pending")
        val entries = List(pending.length()) { index ->
            val entry = pending.getJSONObject(index)
            PendingReminder(
                PlannedReminder(
                    id = entry.getInt("id"),
                    at = Instant.ofEpochMilli(entry.getLong("at")),
                    title = entry.getString("title"),
                    message = entry.getString("message"),
                    notificationId = entry.getString("notificationId"),
                    subscriptionId = entry.getString("subscriptionId"),
                ),
                // Schema 1 used Android JSON, which can escape slashes in zone IDs.
                if (json.has("generation")) entry.getString("signature")
                else kotlinx.serialization.json.Json.parseToJsonElement(entry.getString("signature")).toString(),
            )
        }
        require(entries.size <= 64 && entries.map { it.key }.distinct().size == entries.size && entries.all {
            it.reminder.id in 100_000_000..1_999_999_999 && it.signature.isNotBlank()
        }) { "Antrean pengingat rusak." }
        return ReminderState(
            nativeHandoff = json.getBoolean("nativeHandoff"),
            generation = if (json.has("generation")) json.getString("generation").also { require(it.isNotBlank()) } else null,
            pending = entries,
            delivered = strings(json.getJSONArray("delivered")),
            legacyDelivered = strings(json.getJSONArray("legacyDelivered")),
            backgroundFailure = json.optBoolean("backgroundFailure", false),
        )
    }

    fun write(state: ReminderState) {
        val parent = file.baseFile.parentFile!!
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Folder antrean pengingat tidak dapat dibuat.")
        val entries = JSONArray()
        state.pending.forEach { entry ->
            val reminder = entry.reminder
            entries.put(JSONObject().apply {
                put("id", reminder.id)
                put("at", reminder.at.toEpochMilli())
                put("title", reminder.title)
                put("message", reminder.message)
                put("notificationId", reminder.notificationId)
                put("subscriptionId", reminder.subscriptionId)
                put("signature", entry.signature)
            })
        }
        val text = JSONObject().apply {
            put("version", 1)
            put("nativeHandoff", state.nativeHandoff)
            put("generation", state.generation)
            put("pending", entries)
            put("delivered", JSONArray(state.delivered.toList()))
            put("legacyDelivered", JSONArray(state.legacyDelivered.toList()))
            put("backgroundFailure", state.backgroundFailure)
        }.toString()
        val stream = file.startWrite()
        try {
            stream.write(text.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
        for (directory in listOf(parent, root)) {
            val descriptor = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
            try {
                if (!OsConstants.S_ISDIR(Os.fstat(descriptor).st_mode)) throw IOException("Lokasi sinkronisasi bukan direktori.")
                Os.fsync(descriptor)
            } finally { Os.close(descriptor) }
        }
        if (read() != state) throw IOException("Antrean pengingat gagal diverifikasi.")
    }

    private fun strings(array: JSONArray): Set<String> = (0 until array.length()).map { array.getString(it) }.toSet()
}
