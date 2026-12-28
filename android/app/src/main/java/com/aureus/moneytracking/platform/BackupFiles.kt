package com.aureus.moneytracking.platform

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.aureus.moneytracking.contract.BackupValidationException
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.storage.sha256
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val JSON = "application/json"
private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024

internal fun checkBackupSize(bytes: Int) {
    if (bytes > MAX_BACKUP_BYTES) throw BackupValidationException("Ukuran cadangan melebihi batas 16 MiB.")
}

internal fun readBackupBytes(input: InputStream): ByteArray {
    // A document provider can omit the size or report a smaller size than the stream.
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = input.read(buffer, 0, minOf(buffer.size, MAX_BACKUP_BYTES - bytes.size() + 1))
        if (count == -1) break
        if (count == 0) throw IOException("Berkas tidak dapat dibaca.")
        checkBackupSize(bytes.size() + count)
        bytes.write(buffer, 0, count)
    }
    return bytes.toByteArray()
}

internal fun readBackupText(input: InputStream): String = decodeBackupText(readBackupBytes(input))

internal fun decodeBackupText(bytes: ByteArray): String {
    val text = try {
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        throw BackupValidationException("Berkas cadangan harus menggunakan UTF-8.")
    }
    if (text.firstOrNull { it !in " \r\n\t" } != '{') {
        throw BackupValidationException("Pilih berkas Data.aureus.")
    }
    return text
}

class BackupFiles(context: Context) {
    private val context = context.applicationContext

    fun importIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(JSON, "text/json", "text/plain", "application/octet-stream"))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun open(uri: Uri): InputStream {
        checkDocument(uri)
        return context.contentResolver.openInputStream(uri) ?: throw IOException("Berkas tidak dapat dibuka.")
    }

    suspend fun read(uri: Uri): String = fileIO { open(uri).use(::readBackupText) }

    // Bind the review to the bytes we read, including any UTF-8 byte-order mark.
    internal suspend fun readForRestore(uri: Uri) = fileIO {
        val bytes = open(uri).use(::readBackupBytes)
        BackupCodec.decode(decodeBackupText(bytes)) to bytes.sha256()
    }

    internal suspend fun matchesRevision(uri: Uri, revision: String) = fileIO {
        open(uri).use(::readBackupBytes).sha256() == revision
    }

    suspend fun shareBackup(snapshot: LedgerSnapshot): Intent = fileIO {
        share(backup(snapshot), "Data-", ".aureus", JSON, "Bagikan cadangan Aureus")
    }

    suspend fun shareCsv(snapshot: LedgerSnapshot, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Intent = fileIO {
        share(csv(snapshot, month, zone), "laporan-$month-", ".csv", "text/csv", "Bagikan CSV")
    }

    internal suspend fun shareStreak(days: Int): Intent = fileIO {
        share(streakCardPng(context, days), "streak-", ".png", "image/png", "Bagikan streak")
    }

    suspend fun saveBackup(uri: Uri, snapshot: LedgerSnapshot) = fileIO { save(uri, backup(snapshot)) }

    suspend fun saveCsv(uri: Uri, snapshot: LedgerSnapshot, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()) = fileIO {
        save(uri, csv(snapshot, month, zone))
    }

    private fun backup(snapshot: LedgerSnapshot): ByteArray = BackupCodec.encode(snapshot, Instant.now())
        .encodeToByteArray(throwOnInvalidSequence = true).also { checkBackupSize(it.size) }

    private fun csv(snapshot: LedgerSnapshot, month: YearMonth, zone: ZoneId): ByteArray =
        LedgerQueries.monthlyCsv(snapshot, month, zone).encodeToByteArray(throwOnInvalidSequence = true)

    private fun checkDocument(uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) {
            throw BackupValidationException("Pilih berkas melalui pemilih dokumen Android.")
        }
    }

    private fun save(uri: Uri, bytes: ByteArray) {
        checkDocument(uri)
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Berkas tidak dapat ditulis.")
        output.use { it.write(bytes) }
    }

    /** LocalStorage serializes previews. Never reuse a path granted to a previous viewer. */
    internal fun csvPreview(bytes: ByteArray, displayName: String): Uri {
        checkBackupSize(bytes.size)
        val directory = File(context.cacheDir, "aureus-exports/previews")
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException()
        val previews = directory.listFiles() ?: throw IOException()
        for (old in previews.sortedByDescending { it.lastModified() }.drop(3)) {
            if (!old.delete()) throw IOException()
        }
        val file = File.createTempFile("preview-", ".csv", directory)
        try {
            file.writeBytes(bytes)
            return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, displayName)
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    private fun share(bytes: ByteArray, prefix: String, suffix: String, mime: String, title: String): Intent {
        val directory = File(context.cacheDir, "aureus-exports")
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Folder ekspor tidak dapat dibuat.")
        val file = File.createTempFile(prefix, suffix, directory)
        try {
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(send, title).apply {
                clipData = send.clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    private suspend fun <T> fileIO(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (failure: OutOfMemoryError) {
            throw IOException("Memori tidak cukup untuk memproses berkas. Data di perangkat tidak berubah.", failure)
        }
    }
}
