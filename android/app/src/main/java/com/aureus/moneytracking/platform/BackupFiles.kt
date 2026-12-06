package com.aureus.moneytracking.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.domain.BackupCodec
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BackupFiles(context: Context) {
    private val context = context.applicationContext

    fun importIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "application/json"
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/json", "text/plain", "application/octet-stream"))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Pilih berkas melalui pemilih dokumen Android." }
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Berkas tidak dapat dibuka.")
        try {
            stream.use {
                val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                InputStreamReader(it, decoder).buffered().use { reader -> reader.readText() }
            }
        } catch (failure: OutOfMemoryError) {
            throw IOException("Memori tidak cukup untuk membaca backup. Data lama tidak berubah.", failure)
        }
    }

    suspend fun shareBackup(snapshot: LedgerSnapshot): Intent = withContext(Dispatchers.IO) {
        try {
            share(BackupCodec.encode(snapshot, Instant.now()), "aureus-backup-", "Bagikan backup Aureus")
        } catch (failure: OutOfMemoryError) {
            throw IOException("Memori tidak cukup untuk mengekspor backup.", failure)
        }
    }

    suspend fun shareArchive(raw: String): Intent = withContext(Dispatchers.IO) {
        try {
            share(raw, "aureus-arsip-", "Bagikan arsip pemulihan Aureus")
        } catch (failure: OutOfMemoryError) {
            throw IOException("Memori tidak cukup untuk mengekspor arsip.", failure)
        }
    }

    private fun share(text: String, prefix: String, title: String): Intent {
        val directory = File(context.cacheDir, "aureus-exports")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Folder ekspor tidak dapat dibuat.")
        val file = File.createTempFile(prefix, ".json", directory)
        try {
            file.outputStream().bufferedWriter(Charsets.UTF_8).use { it.write(text) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, "Backup Aureus", uri)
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
}
