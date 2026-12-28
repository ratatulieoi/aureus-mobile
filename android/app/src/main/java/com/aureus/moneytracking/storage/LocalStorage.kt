package com.aureus.moneytracking.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.CsvExport
import com.aureus.moneytracking.domain.emptyLedger
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.platform.checkBackupSize
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal data class StorageStatus(
    val welcome: Boolean = false,
    val restored: Boolean = false,
    val folder: Uri? = null,
    val issue: String? = null,
    val backup: VerifiedBackup? = null,
) {
    val choosingLocation get() = welcome || restored
}

// A ledger generation spans many edits. Only the exact snapshot that passed readback is current.
internal class VerifiedBackup(val source: LedgerState.Ready, val exportedAt: Instant)

/** A reviewed snapshot and its read grant. Never place either in saved instance state. */
class RestoreReview internal constructor(
    val preview: BackupPreview,
    val expected: LedgerState,
    internal val revision: String,
    internal val document: Uri? = null,
    internal val tree: Uri? = null,
) {
    internal fun appliesTo(current: LedgerState) = current === expected
}

private data class Link(
    val generation: String,
    val tree: Uri? = null,
    val dir: Uri? = null,
    val data: String? = null,
    val csv: String? = null,
    val pendingData: String? = null,
    val pendingCsv: String? = null,
    // While choosing a destination, only the exact file the user restored can be reconnected.
    val restoredFrom: String? = null,
)

/** One process writer for the same process-wide repository. The internal ledger is also the retry queue. */
internal class LocalStorage private constructor(private val context: Context) {
    companion object {
        private var instance: LocalStorage? = null
        @Synchronized fun get(context: Context): LocalStorage = instance ?: LocalStorage(context.applicationContext).also { instance = it }
    }

    private val resolver = context.contentResolver
    private val repository = LedgerRepositoryFactory.create(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow<StorageStatus?>(null)
    val status = mutable.asStateFlow()
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "aureus/folder.json")) }
    private val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun read(): Link? {
        val path = file.baseFile.path
        if (listOf(path, "$path.bak", "$path.new").none { File(it).exists() }) return null
        val json = JSONObject(file.readFully().decodeToString(throwOnInvalidSequence = true))
        fun field(key: String) = if (json.has(key)) json.getString(key) else null
        return Link(
            json.getString("generation"), field("tree")?.let(Uri::parse), field("dir")?.let(Uri::parse),
            field("data"), field("csv"), field("pendingData"), field("pendingCsv"), field("restoredFrom"),
        )
    }

    private fun save(link: Link): Link {
        val bytes = JSONObject().put("generation", link.generation).put("tree", link.tree?.toString())
            .put("dir", link.dir?.toString()).put("data", link.data).put("csv", link.csv)
            .put("pendingData", link.pendingData).put("pendingCsv", link.pendingCsv)
            .put("restoredFrom", link.restoredFrom).toString().toByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
        if (read() != link) throw IOException()
        return link
    }

    private fun release(tree: Uri?) {
        if (tree != null) try { resolver.releasePersistableUriPermission(tree, access) } catch (_: Exception) { /* Already revoked. */ }
    }

    private fun select(link: Link, backup: VerifiedBackup? = null) {
        val old = try { read()?.tree } catch (failure: Exception) {
            if (link.tree != null) throw failure
            null
        }
        save(link)
        if (old != link.tree) release(old)
        mutable.value = StorageStatus(folder = link.dir, backup = backup, restored = link.restoredFrom != null)
    }

    private fun requireGrant(tree: Uri) {
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission }) throw SecurityException()
    }

    private fun problem(error: Throwable): String = when (error) {
        is CancellationException -> throw error
        is FolderProblem -> checkNotNull(error.message)
        is SecurityException -> "Akses ditolak. Pilih ulang folder dan beri izin."
        is BackupValidationException -> "Periksa format dan ukuran Data.aureus (maks. 16 MiB)."
        is OutOfMemoryError -> "Memori tidak cukup. Tutup aplikasi lain dan coba lagi."
        else -> "Periksa izin dan ruang kosong. Jika masih gagal, ganti folder."
    }

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            try { block() }
            catch (error: Exception) { throw FolderProblem(problem(error)) }
            catch (error: OutOfMemoryError) { throw FolderProblem(problem(error)) }
        }
    }

    private fun checkCurrent(expected: LedgerState.Ready) {
        if (repository.state.value !== expected) throw FolderProblem("Data berubah. Pilih ulang folder.")
    }

    suspend fun device(expected: LedgerState.Ready) = locked {
        checkCurrent(expected)
        select(Link(expected.generation))
    }

    suspend fun openCsv(expected: LedgerState.Ready, view: (Uri) -> Unit) = locked {
        val status = mutable.value
        if (status?.folder == null || status.backup?.source !== expected || status.issue != null || repository.state.value !== expected) {
            throw FolderProblem("Transaksi.csv belum siap. Tunggu sebentar.")
        }
        var verified: VerifiedBackup? = null
        val report = try {
            val link = read()
            val tree = link?.tree
            val dir = link?.dir
            if (link == null || tree == null || dir == null || link.generation != expected.generation ||
                dir != status.folder || link.pendingData != null || link.data == null
            ) throw FolderProblem(FOLDER_CHANGED)
            requireGrant(tree)
            val folder = LedgerFolder(resolver, tree)
            folder.verify(dir, DATA, link.data)
            verified = status.backup
            if (link.pendingCsv != null || link.csv == null || link.csv != reportBytes(expected, ZoneId.systemDefault()).sha256()) {
                throw FolderProblem("Transaksi.csv belum diperbarui. Pilih Coba lagi.")
            }
            folder.report(dir, link.csv)
        } catch (error: Exception) {
            val message = when (error) {
                is CancellationException -> throw error
                is FolderProblem, is SecurityException -> problem(error)
                else -> "Transaksi.csv tidak terbaca. Periksa izin folder."
            }
            failed(message, verified)
            return@locked
        }
        val uri = try {
            BackupFiles(context).csvPreview(report, REPORT)
        } catch (_: IOException) {
            throw FolderProblem("Gagal membuka CSV. Periksa ruang kosong.")
        }
        withContext(Dispatchers.Main.immediate) {
            if (repository.state.value !== expected) throw FolderProblem("Data berubah. Tunggu sampai CSV diperbarui.")
            view(uri)
        }
    }

    private fun reportBytes(ready: LedgerState.Ready, zone: ZoneId): ByteArray {
        val bytes = CsvExport.all(ready.snapshot, zone).encodeToByteArray(throwOnInvalidSequence = true)
        checkBackupSize(bytes.size)
        return bytes
    }

    private fun backupBytes(ready: LedgerState.Ready, exportedAt: Instant): ByteArray {
        val bytes = BackupCodec.encode(ready.snapshot, exportedAt).encodeToByteArray(throwOnInvalidSequence = true)
        checkBackupSize(bytes.size)
        return bytes
    }

    suspend fun pick(tree: Uri, expected: LedgerState.Ready) = locked {
        checkCurrent(expected)
        if (tree.scheme != "content" || !DocumentsContract.isTreeUri(tree)) throw SecurityException()
        val folder = LedgerFolder(resolver, tree)
        val dir = folder.directory()
        val active = read()?.takeIf { it.generation == expected.generation }
        val reconnect = active?.tree == tree && active.dir == dir
        val source = active?.restoredFrom?.let { revision ->
            folder.open(dir)?.also {
                if (it.revision != revision) throw FolderProblem("Data.aureus berbeda. Pilih folder kosong.")
            }
        }
        if (!reconnect && source == null) folder.ensureNew(dir)
        resolver.takePersistableUriPermission(tree, access)
        try {
            requireGrant(tree)
            checkCurrent(expected)
            val zone = ZoneId.systemDefault()
            if (reconnect) {
                select(checkNotNull(active))
                schedule(expected, zone)
            } else if (source != null) {
                val csv = CsvExport.all(source.preview.snapshot, zone).toByteArray().sha256()
                folder.recover(dir, source)
                checkCurrent(expected)
                select(Link(expected.generation, tree, dir, source.revision, csv))
                schedule(expected, zone)
            } else {
                // The active link remains the retry queue until both new files pass readback.
                val exportedAt = Instant.now()
                val data = backupBytes(expected, exportedAt)
                val report = reportBytes(expected, zone)
                val revision = data.sha256()
                val csv = report.sha256()
                val job = currentCoroutineContext()
                folder.publishNew(dir, data, revision, report, csv) {
                    requireGrant(tree)
                    job.ensureActive()
                    checkCurrent(expected)
                }
                select(Link(expected.generation, tree, dir, revision, csv), VerifiedBackup(expected, exportedAt))
            }
        } catch (failure: Throwable) {
            if (active?.tree != tree) release(tree)
            throw failure
        }
    }

    // A document grant alone cannot list siblings. Inspect an already connected folder
    // only when the selected document is its Data.aureus, or use a tree the user picks.
    suspend fun reviewFile(document: Uri, expected: LedgerState): RestoreReview = locked {
        val (preview, revision) = try {
            BackupFiles(context).readForRestore(document)
        } catch (_: BackupValidationException) {
            throw FolderProblem("Berkas tidak valid. Pilih Data.aureus yang utuh, maksimal 16 MiB.")
        } catch (_: SecurityException) {
            throw FolderProblem("Akses berkas ditolak. Pilih berkas atau lokasi lain.")
        } catch (_: IOException) {
            throw FolderProblem("Berkas tidak terbaca. Periksa lalu coba lagi.")
        }
        // A damaged folder link must not prevent recovery from a separate file.
        val link = try { read() } catch (_: Exception) { null }
        val tree = link?.tree
        val dir = link?.dir
        if (tree != null && dir != null && tree.authority == document.authority &&
            DocumentsContract.isDocumentUri(context, document) &&
            resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission } &&
            LedgerFolder(resolver, tree).isDataFile(dir, document)
        ) return@locked reviewTree(tree, expected, revision)
        RestoreReview(preview, expected, revision, document = document)
    }

    suspend fun checkFolder(tree: Uri, review: RestoreReview): RestoreReview = locked {
        reviewTree(tree, review.expected, review.revision)
    }

    private fun reviewTree(tree: Uri, expected: LedgerState, revision: String): RestoreReview {
        val folder = LedgerFolder(resolver, tree)
        val book = folder.open(folder.directory(createIfMissing = false))
            ?: throw FolderProblem("Pilih folder yang berisi data Aureus.")
        // Only a complete staged write descended from the selected file can supersede it.
        if (book.revision != revision && book.base != revision) throw FolderProblem(FOLDER_CHANGED)
        return RestoreReview(book.preview, expected, book.revision, tree = tree)
    }

    suspend fun restore(review: RestoreReview): WriteResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val expected = review.expected
            val revision = review.revision
            val unchanged = try {
                if (review.tree != null) reviewTree(review.tree, expected, revision).revision == revision
                else BackupFiles(context).matchesRevision(checkNotNull(review.document), revision)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } catch (_: OutOfMemoryError) {
                false
            }
            if (!unchanged) return@withLock WriteResult.Rejected("Data berubah. Pilih ulang berkas.")
            val result = repository.restore(review.preview, expected)
            if (result is WriteResult.Committed) {
                val ready = repository.state.value as LedgerState.Ready
                // Disconnect only after a verified replacement. Do not write to the old tree.
                try {
                    select(Link(ready.generation, restoredFrom = revision))
                } catch (_: Exception) {
                    // A link failure must not turn a committed restore into a second restore attempt.
                    mutable.value = StorageStatus(restored = true, issue = "Pilih ulang lokasi penyimpanan.")
                }
            }
            result
        }
    }

    fun schedule(ready: LedgerState.Ready, zone: ZoneId) {
        scope.launch {
            mutex.withLock {
                if (repository.state.value !== ready) return@withLock
                try {
                    sync(ready, zone)
                } catch (failure: Exception) {
                    failed(problem(failure))
                } catch (failure: OutOfMemoryError) {
                    failed(problem(failure))
                }
            }
        }
    }

    private fun failed(reason: String, backup: VerifiedBackup? = null) {
        mutable.value = (mutable.value ?: StorageStatus(welcome = true)).copy(issue = reason, backup = backup)
    }

    private fun sync(ready: LedgerState.Ready, zone: ZoneId) {
        var link = read()
        if (link == null) {
            val native = NativeLedgerCodec.decode(File(context.noBackupFilesDir, "aureus/ledger.json").readText())
            if (native.generation != ready.generation) throw IOException()
            if (ready.snapshot == emptyLedger()) {
                mutable.value = StorageStatus(welcome = true)
                return
            }
            link = save(Link(ready.generation))
        }
        if (link.generation != ready.generation) {
            select(Link(ready.generation))
            if (link.tree != null) failed("Folder lama tidak berubah. Pilih folder baru.")
            return
        }
        val tree = link.tree
        if (tree == null) {
            mutable.value = StorageStatus(restored = link.restoredFrom != null)
            return
        }
        val dir = checkNotNull(link.dir)
        val status = StorageStatus(folder = dir)
        mutable.value = status
        requireGrant(tree)
        val folder = LedgerFolder(resolver, tree)
        val snapshot = ready.snapshot
        val pending = link.pendingData
        if (pending != null) {
            val recovered = folder.resume(dir, DATA, link.data, pending)
            link = save(link.copy(data = recovered, pendingData = null))
        }
        val disk = folder.current(dir)
        if (disk == null && link.data != null) throw FolderProblem("Data.aureus tidak ditemukan. Periksa atau ganti folder.")
        if (disk?.revision != link.data) throw FolderProblem(FOLDER_CHANGED)
        val exportedAt = if (disk?.preview?.snapshot == snapshot) {
            // Rechecking an unchanged file must not advance its backup date.
            checkNotNull(disk.preview.exportedAt)
        } else {
            val timestamp = Instant.now()
            val data = backupBytes(ready, timestamp)
            val digest = data.sha256()
            link = save(link.copy(pendingData = digest))
            folder.publish(dir, DATA, link.data, digest, data)
            link = save(link.copy(data = digest, pendingData = null))
            timestamp
        }
        val backup = VerifiedBackup(ready, exportedAt)
        try {
            val report = reportBytes(ready, zone)
            val target = report.sha256()
            val pendingCsv = link.pendingCsv
            if (pendingCsv != null) {
                val recovered = folder.resume(dir, REPORT, link.csv, pendingCsv)
                link = save(link.copy(csv = recovered, pendingCsv = null))
            }
            val csv = folder.digest(dir, REPORT)
            if (csv != null && csv != target && csv != link.csv) {
                throw FolderProblem("Pindahkan Transaksi.csv yang berbeda, lalu coba lagi.")
            }
            if (csv != target) {
                link = save(link.copy(csv = csv, pendingCsv = target))
                folder.publish(dir, REPORT, csv, target, report)
            }
            if (link.csv != target || link.pendingCsv != null) save(link.copy(csv = target, pendingCsv = null))
            mutable.value = status.copy(backup = backup)
        } catch (failure: Exception) {
            failed(problem(failure), backup)
        }
    }
}
