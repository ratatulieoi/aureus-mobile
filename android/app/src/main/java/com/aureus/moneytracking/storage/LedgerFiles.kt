package com.aureus.moneytracking.storage

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

internal data class DiskRevision(val ledger: String?, val established: Boolean)

internal class LedgerFiles(
    private val directory: File,
    private val rename: (File, File) -> Unit = { from, to -> Os.rename(from.path, to.path) },
    private val syncDirectory: (File) -> Unit = ::fsyncDirectory,
) {
    private val ledger = File(directory, "ledger.json")
    private val established = File(directory, "ledger-established")

    fun revision() = DiskRevision(read(ledger)?.sha256(), established.exists())

    fun readLedger(): String? = read(ledger)?.let {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(it)).toString()
    }

    private fun entries(): Array<String> = directory.list() ?: if (directory.exists()) throw IOException() else emptyArray()

    private fun read(file: File): ByteArray? {
        val names = entries()
        val backup = File(directory, "${file.name}.bak")
        // AtomicFile.openRead can discard one side when older ledger generations compete.
        if ("${file.name}.new" in names || (file.name in names && backup.name in names)) throw IOException()
        if (backup.name in names) {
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
        // Only mark the ledger established after its first successful rename.
        if (!expected.established) write(established, byteArrayOf(1)) {}
        val actual = revision()
        if (actual != DiskRevision(bytes.sha256(), true)) throw IOException()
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
