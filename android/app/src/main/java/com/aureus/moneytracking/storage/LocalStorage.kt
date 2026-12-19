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
    val folder: String? = null,
    val saving: Boolean = false,
    val issue: String? = null,
)

internal class FolderReview(val tree: Uri, val dir: Uri, val book: FolderBook, val expected: LedgerState.Ready)

private data class Link(
    val generation: String,
    val tree: Uri? = null,
    val dir: Uri? = null,
    val data: String? = null,
    val csv: String? = null,
    val pendingData: String? = null,
    val pendingCsv: String? = null,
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
            field("data"), field("csv"), field("pendingData"), field("pendingCsv"),
        )
    }

    private fun save(link: Link): Link {
        val bytes = JSONObject().put("generation", link.generation).put("tree", link.tree?.toString())
            .put("dir", link.dir?.toString()).put("data", link.data).put("csv", link.csv)
            .put("pendingData", link.pendingData).put("pendingCsv", link.pendingCsv).toString().toByteArray()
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

    private fun select(link: Link, saving: Boolean = link.tree != null) {
        val old = try { read()?.tree } catch (failure: Exception) {
            if (link.tree != null) throw failure
            null
        }
        save(link)
        if (old != link.tree) release(old)
        mutable.value = StorageStatus(folder = link.dir?.let(DocumentsContract::getDocumentId), saving = saving)
    }

    private fun requireGrant(tree: Uri) {
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission }) throw SecurityException()
    }

    private fun problem(error: Throwable): String = when (error) {
        is CancellationException -> throw error
        is FolderProblem -> checkNotNull(error.message)
        is SecurityException -> "Akses folder ditolak. Pilih kembali folder dan izinkan Aureus membaca dan menulis berkas."
        is BackupValidationException -> "Data.aureus tidak valid, versinya tidak didukung, atau ukuran berkas melebihi 16 MiB."
        is OutOfMemoryError -> "Memori tidak cukup. Tutup aplikasi lain dan coba lagi."
        else -> "Periksa ruang penyimpanan dan izin folder. Pilih folder yang mendukung penggantian nama berkas."
    }

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            try { block() }
            catch (error: Exception) { throw FolderProblem(problem(error)) }
            catch (error: OutOfMemoryError) { throw FolderProblem(problem(error)) }
        }
    }

    private fun checkCurrent(expected: LedgerState.Ready) {
        if (repository.state.value !== expected) throw FolderProblem("Data berubah. Pilih kembali folder untuk memeriksanya.")
    }

    suspend fun device(expected: LedgerState.Ready) = locked {
        checkCurrent(expected)
        select(Link(expected.generation))
    }

    suspend fun openCsv(expected: LedgerState.Ready, view: (Uri) -> Unit) = locked {
        val status = mutable.value
        if (status?.folder == null || status.saving || status.issue != null || repository.state.value !== expected) {
            throw FolderProblem("Transaksi.csv belum siap. Tunggu sampai data dan CSV tersimpan.")
        }
        val report = try {
            val link = read()
            val tree = link?.tree
            val dir = link?.dir
            if (link == null || tree == null || dir == null || link.generation != expected.generation ||
                DocumentsContract.getDocumentId(dir) != status.folder || link.pendingData != null || link.pendingCsv != null ||
                link.data == null || link.csv == null || link.csv != reportBytes(expected, ZoneId.systemDefault()).sha256()
            ) throw FolderProblem("Transaksi.csv belum diperbarui. Pilih Coba lagi.")
            requireGrant(tree)
            LedgerFolder(resolver, tree).report(dir, link.csv)
        } catch (error: Exception) {
            val message = when (error) {
                is CancellationException -> throw error
                is FolderProblem, is SecurityException -> problem(error)
                else -> "Transaksi.csv tidak dapat dibaca. Periksa berkas dan izin folder, lalu pilih Coba lagi."
            }
            failed(message)
            return@locked
        }
        val uri = try {
            BackupFiles(context).csvPreview(report, REPORT)
        } catch (_: IOException) {
            throw FolderProblem("Salinan sementara CSV tidak dapat dibuat. Periksa ruang penyimpanan perangkat.")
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

    private fun backupBytes(ready: LedgerState.Ready): ByteArray {
        val bytes = BackupCodec.encode(ready.snapshot, Instant.now()).encodeToByteArray(throwOnInvalidSequence = true)
        checkBackupSize(bytes.size)
        return bytes
    }

    suspend fun pick(tree: Uri, expected: LedgerState.Ready, open: Boolean): FolderReview? = locked {
        checkCurrent(expected)
        if (tree.scheme != "content" || !DocumentsContract.isTreeUri(tree)) throw SecurityException()
        val folder = LedgerFolder(resolver, tree)
        val dir = folder.directory(!open)
        if (open) return@locked FolderReview(tree, dir, folder.open(dir), expected)
        val active = read()
        val reconnect = active != null && active.tree == tree && active.dir == dir && active.generation == expected.generation
        if (!reconnect) folder.ensureNew(dir)
        resolver.takePersistableUriPermission(tree, access)
        try {
            requireGrant(tree)
            checkCurrent(expected)
            if (reconnect) {
                select(checkNotNull(active))
                schedule(expected, ZoneId.systemDefault())
            } else {
                // The active link remains the retry queue until both new files pass readback.
                val data = backupBytes(expected)
                val report = reportBytes(expected, ZoneId.systemDefault())
                val revision = data.sha256()
                val csv = report.sha256()
                val job = currentCoroutineContext()
                folder.publishNew(dir, data, revision, report, csv) {
                    requireGrant(tree)
                    job.ensureActive()
                    checkCurrent(expected)
                }
                select(Link(expected.generation, tree, dir, revision, csv), saving = false)
            }
        } catch (failure: Throwable) {
            if (active?.tree != tree) release(tree)
            throw failure
        }
        null
    }

    suspend fun restore(review: FolderReview): WriteResult {
        return try {
            locked {
                checkCurrent(review.expected)
                val folder = LedgerFolder(resolver, review.tree)
                val old = read()?.tree
                resolver.takePersistableUriPermission(review.tree, access)
                try {
                    requireGrant(review.tree)
                    val book = folder.open(review.dir)
                    if (review.book != book) throw FolderProblem("Data folder berubah. Periksa kembali sebelum membuka.")
                    folder.recover(review.dir, book)
                    val report = CsvExport.all(book.preview.snapshot, ZoneId.systemDefault()).toByteArray().sha256()
                    val result = repository.restore(book.preview, review.expected)
                    if (result is WriteResult.Committed) {
                        val ready = repository.state.value as LedgerState.Ready
                        // An interrupted link change cannot redirect a replacement generation into the old folder.
                        try {
                            select(Link(ready.generation, review.tree, review.dir, book.revision, report))
                        } catch (_: Exception) {
                            mutable.value = StorageStatus(issue = "Data dipulihkan di perangkat. Hubungkan kembali folder.")
                        }
                    } else if (old != review.tree) release(review.tree)
                    result
                } catch (failure: Throwable) {
                    if (old != review.tree) release(review.tree)
                    throw failure
                }
            }
        } catch (error: FolderProblem) { WriteResult.Rejected(checkNotNull(error.message)) }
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

    private fun failed(reason: String) {
        mutable.value = (mutable.value ?: StorageStatus(welcome = true)).copy(saving = false, issue = reason)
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
            if (link.tree != null) failed("Data di perangkat sudah diganti. Isi folder tidak berubah. Pilih kembali folder penyimpanan.")
            return
        }
        val tree = link.tree
        if (tree == null) {
            mutable.value = StorageStatus()
            return
        }
        val dir = checkNotNull(link.dir)
        val status = StorageStatus(folder = DocumentsContract.getDocumentId(dir))
        mutable.value = status.copy(saving = true)
        requireGrant(tree)
        val folder = LedgerFolder(resolver, tree)
        val snapshot = ready.snapshot
        val pending = link.pendingData
        if (pending != null) {
            val recovered = folder.resume(dir, DATA, link.data, pending)
            link = save(link.copy(data = recovered, pendingData = null))
        }
        val disk = folder.current(dir)
        if (disk?.revision != link.data) throw FolderProblem("Data di folder berubah. Pilih Buka data dari folder untuk memeriksanya atau simpan data perangkat ke folder lain.")
        if (disk?.preview?.snapshot != snapshot) {
            val data = backupBytes(ready)
            val digest = data.sha256()
            link = save(link.copy(pendingData = digest))
            folder.publish(dir, DATA, link.data, digest, data)
            link = save(link.copy(data = digest, pendingData = null))
        }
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
            mutable.value = status
        } catch (failure: Exception) {
            failed("Data.aureus tersimpan. CSV belum diperbarui. ${problem(failure)}")
        }
    }
}
