package com.aureus.moneytracking.platform

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import com.aureus.moneytracking.contract.PlannedReminder
import java.io.File
import java.io.IOException
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

internal data class PendingReminder(val reminder: PlannedReminder, val signature: String) {
    val key: String get() = JSONArray(listOf(reminder.notificationId, reminder.subscriptionId, reminder.at.toEpochMilli())).toString()
}

internal data class ReminderState(
    val nativeHandoff: Boolean = false,
    val pending: List<PendingReminder> = emptyList(),
    // shortcut: keep 128 recent delivery keys, retain more if backward clock replay must cover older history.
    val delivered: Set<String> = emptySet(),
    val legacyDelivered: Set<String> = emptySet(),
    val backgroundFailure: Boolean = false,
)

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
                entry.getString("signature"),
            )
        }
        require(entries.size <= 64 && entries.map { it.key }.distinct().size == entries.size && entries.all {
            it.reminder.id in 100_000_000..1_999_999_999 && it.signature.isNotBlank()
        }) { "Antrean pengingat rusak." }
        return ReminderState(
            nativeHandoff = json.getBoolean("nativeHandoff"),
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
