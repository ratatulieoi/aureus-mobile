package com.aureus.moneytracking.storage

import android.system.Os
import android.system.OsConstants
import com.aureus.moneytracking.domain.*
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.serialization.json.JsonPrimitive

internal data class ArchiveRevision(val base: String?, val backup: String?, val pending: String?) {
    val ambiguous: Boolean get() = pending != null || (base != null && backup != null)
}

internal data class DiskRevision(val ledger: String?, val archive: ArchiveRevision?, val established: Boolean)

internal class LegacyArchive(val raw: String, val digest: String, val values: Map<String, String>)

/** All access is serialized by the process repository. Only the WebView reader creates the archive. */
internal class LedgerFiles(
    private val directory: File,
    private val rename: (File, File) -> Unit = { from, to -> Os.rename(from.path, to.path) },
    private val syncDirectory: (File) -> Unit = ::fsyncDirectory,
) {
    private val ledger = File(directory, "ledger.json")
    private val established = File(directory, "ledger-established")
    val archive = File(directory, "legacy-archive.json")

    fun revision(): DiskRevision {
        // A recovery confirmation covers every archive file, even when no generation is safe to read.
        val names = entries()
        fun digest(name: String) = if (name in names) File(directory, name).readBytes().sha256() else null
        val raw = ArchiveRevision(digest(archive.name), digest("${archive.name}.bak"), digest("${archive.name}.new"))
        val captured = raw.takeIf { it.base != null || it.backup != null || it.pending != null }
        return DiskRevision(read(ledger)?.sha256(), captured, established.exists())
    }

    fun readLedger(): String? = read(ledger)?.let {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(it)).toString()
    }

    fun readArchive(): LegacyArchive? {
        val bytes = read(archive) ?: return null
        if (bytes.any { it < 0 }) throw IOException()
        val raw = bytes.toString(Charsets.US_ASCII)
        val root = FinancialJson.parse(raw).obj("archive")
        root.only(setOf("archiveVersion", "payloadSha256", "payload"), "archive")
        if (root["archiveVersion"] != JsonPrimitive(1)) throw IOException()
        val payload = root.required("payload", "archive").text("archive.payload")
        if (payload.any { it.code > 127 }) throw IOException()
        val digest = payload.toByteArray(Charsets.US_ASCII).sha256()
        if (root["payloadSha256"] != JsonPrimitive(digest)) throw IOException()
        val capture = FinancialJson.parse(payload).obj("capture")
        capture.only(setOf("version", "origin", "capturedAtEpochMillis", "values"), "capture")
        if (capture["version"] != JsonPrimitive(1) || capture["origin"] != JsonPrimitive("https://localhost")) throw IOException()
        integer(capture.required("capturedAtEpochMillis", "capture"), "capture.capturedAtEpochMillis", 1, Long.MAX_VALUE)
        val values = linkedMapOf<String, String>()
        capture.required("values", "capture").array("capture.values").forEach { entry ->
            val pair = entry.array("capture.pair")
            if (pair.size != 2 || values.put(pair[0].text("key"), pair[1].text("value")) != null) throw IOException()
        }
        return LegacyArchive(raw, digest, values)
    }

    private fun entries(): Array<String> = directory.list() ?: if (directory.exists()) throw IOException() else emptyArray()

    private fun read(file: File): ByteArray? {
        val names = entries()
        val backup = File(directory, "${file.name}.bak")
        // AtomicFile.openRead can discard one side when older ledger generations compete.
        if ("${file.name}.new" in names || (file.name in names && backup.name in names)) throw IOException()
        if (backup.name in names) {
            if (file == archive) return backup.readBytes()
            rename(backup, file)
            syncDirectory(directory)
        } else if (file.name !in names) return null
        return file.readBytes()
    }

    fun preservePrevious(expected: DiskRevision): File? {
        val digest = expected.ledger ?: return null
        val old = read(ledger) ?: throw IOException()
        if (old.sha256() != digest) throw IOException()
        val copy = File(directory, "recovery-$digest.json")
        if (!copy.exists()) write(copy, old) { if (copy.exists()) throw IOException() }
        if (!copy.readBytes().contentEquals(old)) throw IOException()
        return copy
    }

    fun replace(text: String, expected: DiskRevision): DiskRevision {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException()
        val bytes = text.toByteArray()
        write(ledger, bytes) { if (revision() != expected) throw IOException() }
        // Unlike the archive, this marker exists only after the first successful ledger rename.
        if (!expected.established) write(established, byteArrayOf(1)) {}
        val actual = revision()
        if (actual != DiskRevision(bytes.sha256(), expected.archive, true)) throw IOException()
        return actual
    }

    private fun write(target: File, bytes: ByteArray, beforeRename: () -> Unit) {
        // Same-directory rename is the commit point on every supported API, including pre-30 Android.
        val staged = File(directory, "${target.name}.pending")
        try {
            staged.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            if (!staged.readBytes().contentEquals(bytes)) throw IOException()
            beforeRename()
            rename(staged, target)
            syncDirectory(directory)
            syncDirectory(checkNotNull(directory.parentFile))
        } finally {
            staged.delete()
        }
    }
}

private fun fsyncDirectory(directory: File) {
    val descriptor = Os.open(directory.path, OsConstants.O_RDONLY, 0)
    try {
        if (!OsConstants.S_ISDIR(Os.fstat(descriptor).st_mode)) throw IOException()
        Os.fsync(descriptor)
    } finally {
        Os.close(descriptor)
    }
}
