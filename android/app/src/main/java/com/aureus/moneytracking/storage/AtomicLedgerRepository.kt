package com.aureus.moneytracking.storage

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import com.aureus.moneytracking.migration.LegacyMigration
import com.aureus.moneytracking.migration.readLegacyWebStorage
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal class AtomicLedgerRepository(private val context: Context) : LedgerRepository {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow<LedgerState>(LedgerState.Loading)
    override val state: StateFlow<LedgerState> = mutableState.asStateFlow()
    private val directory = File(context.noBackupFilesDir, "aureus")
    private val file = AtomicFile(File(directory, "ledger.json"))
    private val archive = AtomicFile(File(directory, "legacy-archive.json"))
    private var current: NativeLedger? = null
    private var pending: NativeLedger? = null

    override suspend fun initialize(allowLegacyMigration: Boolean): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (mutableState.value is LedgerState.Ready || mutableState.value is LedgerState.MigrationReview) return@withLock
            mutableState.value = LedgerState.Loading
            try {
                val saved = readAtomic(file)
                if (saved != null) {
                    val value = NativeLedgerCodec.decode(saved)
                    verifyMigrationArchive(value.migration)
                    current = value
                    pending = null
                    mutableState.value = LedgerState.Ready(value.snapshot)
                    return@withLock
                }
                if (!allowLegacyMigration) {
                    recovery("Buka Aureus untuk menyelesaikan migrasi penyimpanan sebelum menjalankan pengingat.")
                    return@withLock
                }
                val capture = readLegacyWebStorage(context)
                if (capture.archiveFile.canonicalFile != archive.baseFile.canonicalFile) throw IOException("Lokasi arsip migrasi tidak sesuai")
                val verifiedArchive = verifiedArchive() ?: throw IOException("Arsip migrasi tidak ditemukan setelah penangkapan")
                if (verifiedArchive.values != capture.values) throw IOException("Isi arsip berbeda dari hasil penangkapan")
                val candidate = LegacyMigration.prepare(verifiedArchive.values, ZoneId.systemDefault())
                val native = NativeLedger(candidate.snapshot, MigrationMetadata(candidate.source, verifiedArchive.digest))
                if (candidate.notices.isNotEmpty()) {
                    pending = native
                    mutableState.value = LedgerState.MigrationReview(candidate.source, candidate.notices)
                } else commit(native)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                recovery("Penyimpanan tidak dapat dibuka. Data lama tidak diubah. ${error.message.orEmpty()}")
            } catch (_: OutOfMemoryError) {
                recovery("Memori tidak cukup untuk membaca seluruh ledger. Data tidak diganti. Tutup aplikasi lain lalu coba lagi.")
            }
            Unit
        }
    }

    override suspend fun acceptMigration(): WriteResult = lockedWrite {
        val candidate = pending
        if (mutableState.value !is LedgerState.MigrationReview || candidate == null) return@lockedWrite WriteResult.Rejected("Tidak ada migrasi yang menunggu persetujuan.")
        if (verifiedArchive()?.digest != candidate.migration.archiveSha256) throw IOException("Arsip migrasi berubah atau tidak dapat diverifikasi")
        commit(candidate)
    }

    override suspend fun readLegacyArchive(): String? = withContext(Dispatchers.IO) {
        mutex.withLock { verifiedArchive()?.raw }
    }

    override suspend fun addTransaction(draft: TransactionDraft): WriteResult = mutate { snapshot ->
        Categories.validateDraft(draft, snapshot.categories, null)
        val now = Instant.now()
        val at = CalendarDates.manual(draft, null, now, ZoneId.systemDefault())
        val ids = snapshot.transactions.mapTo(mutableSetOf()) { it.id }
        val id = (1..32).asSequence().map { "tx_${UUID.randomUUID()}" }.firstOrNull { it !in ids }
            ?: invalid("id", "gagal membuat ID unik setelah 32 percobaan")
        snapshot.copy(transactions = listOf(Transaction(id, draft.type, draft.amount, draft.category.jsTrim(), draft.description.jsTrim(), at)) + snapshot.transactions)
    }

    override suspend fun updateTransaction(id: String, draft: TransactionDraft): WriteResult = mutate { snapshot ->
        val original = snapshot.transactions.find { it.id == id } ?: invalid("id", "transaksi tidak ditemukan")
        Categories.validateDraft(draft, snapshot.categories, original)
        val at = CalendarDates.manual(draft, original, Instant.now(), ZoneId.systemDefault())
        snapshot.copy(transactions = snapshot.transactions.map {
            if (it.id == id) it.copy(type = draft.type, amount = draft.amount, category = draft.category.jsTrim(), description = draft.description.jsTrim(), date = at) else it
        })
    }

    override suspend fun deleteTransaction(id: String): WriteResult = mutate { snapshot ->
        if (snapshot.transactions.none { it.id == id }) invalid("id", "transaksi tidak ditemukan")
        snapshot.copy(transactions = snapshot.transactions.filterNot { it.id == id })
    }

    override suspend fun addCategory(type: TransactionType, name: String): WriteResult = mutate { snapshot ->
        snapshot.copy(categories = Categories.add(snapshot.categories, type, name))
    }

    override suspend fun removeCategory(type: TransactionType, name: String): WriteResult = mutate { snapshot ->
        val names = Categories.list(snapshot.categories, type)
        if (name !in names) invalid("category", "kategori tidak ditemukan")
        snapshot.copy(categories = Categories.replace(snapshot.categories, type, names.filterNot { it == name }))
    }

    override suspend fun restore(preview: BackupPreview): WriteResult = lockedWrite {
        if (preview.version !in setOf("2.0", "3.0", "4.0", "5.0", "6.0")) invalid("backup.version", "versi tidak didukung")
        val snapshot = FinancialJson.validateSnapshot(preview.snapshot.frozen()).copy(notificationPreferences = NotificationPreferences(false)).frozen()
        // The UI confirms replacement. A recovery restore never deletes or rewrites the raw archive.
        val digest = try { verifiedArchive()?.digest } catch (_: Exception) { null }
        commit(NativeLedger(snapshot, MigrationMetadata("backup:${preview.version}", digest)))
    }

    override suspend fun reconcile(now: Instant, zone: ZoneId): WriteResult = lockedWrite {
        val value = ready() ?: return@lockedWrite WriteResult.Rejected("Ledger belum siap. Buka atau pulihkan data terlebih dahulu.")
        val result = SubscriptionEngine.reconcile(value.snapshot, now, zone)
        if (result.snapshot == value.snapshot) WriteResult.Committed(result.blocked)
        else commit(value.copy(snapshot = result.snapshot), result.blocked)
    }

    private suspend fun mutate(change: (LedgerSnapshot) -> LedgerSnapshot): WriteResult = lockedWrite {
        val value = ready() ?: return@lockedWrite WriteResult.Rejected("Ledger belum siap. Buka atau pulihkan data terlebih dahulu.")
        val snapshot = FinancialJson.validateSnapshot(change(value.snapshot).frozen())
        commit(value.copy(snapshot = snapshot))
    }

    private fun ready(): NativeLedger? {
        if (mutableState.value !is LedgerState.Ready) return null
        val expected = current ?: return null
        try {
            val text = readAtomic(file) ?: throw IOException("Ledger native tidak ditemukan")
            if (NativeLedgerCodec.decode(text) != expected) throw IOException("Ledger di disk berubah setelah pembacaan terakhir")
            verifyMigrationArchive(expected.migration)
        } catch (error: Exception) {
            recovery("Ledger di disk tidak dapat diverifikasi. Coba buka ulang atau pulihkan backup. Data tidak ditimpa.")
            throw error
        }
        return expected
    }

    private suspend fun lockedWrite(operation: () -> WriteResult): WriteResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try { operation() }
            catch (error: CancellationException) { throw error }
            catch (error: Exception) { WriteResult.Rejected((mutableState.value as? LedgerState.Recovery)?.message ?: error.message ?: "Perubahan gagal disimpan. Data sebelumnya tidak diganti.") }
            catch (_: OutOfMemoryError) { WriteResult.Rejected((mutableState.value as? LedgerState.Recovery)?.message ?: "Memori tidak cukup. Perubahan tidak disimpan.") }
        }
    }

    private fun commit(value: NativeLedger, blocked: List<String> = emptyList()): WriteResult {
        val frozen = value.copy(snapshot = FinancialJson.validateSnapshot(value.snapshot.frozen()))
        val text = NativeLedgerCodec.encode(frozen)
        if (NativeLedgerCodec.decode(text) != frozen) throw IOException("Verifikasi sebelum komit gagal")
        var started = false
        try {
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Direktori penyimpanan tidak dapat dibuat")
            started = true
            val output = file.startWrite()
            try {
                output.write(text.toByteArray(Charsets.UTF_8))
                output.fd.sync()
                file.finishWrite(output)
            } catch (error: Throwable) {
                file.failWrite(output)
                throw error
            }
            syncDirectory(directory)
            syncDirectory(context.noBackupFilesDir)
            val reread = readAtomic(file) ?: throw IOException("Ledger hilang setelah komit")
            if (reread != text || NativeLedgerCodec.decode(reread) != frozen) throw IOException("Verifikasi komit gagal; jangan ulangi perubahan sebelum membuka ulang data")
            current = frozen
            pending = null
            mutableState.value = LedgerState.Ready(frozen.snapshot)
            return WriteResult.Committed(immutable(blocked))
        } catch (error: Throwable) {
            if (started) recovery("Hasil penyimpanan belum dapat diverifikasi. Buka ulang Aureus sebelum mengubah data lagi.")
            throw error
        }
    }

    private fun recovery(message: String) {
        current = null
        pending = null
        mutableState.value = LedgerState.Recovery(message, emptyList())
    }

    private fun readAtomic(target: AtomicFile): String? {
        val base = target.baseFile
        fun present(): Boolean {
            val names = base.parentFile?.list()
            if (names == null && base.parentFile?.exists() == true) throw IOException("Direktori penyimpanan tidak dapat diperiksa")
            return names?.any { it == base.name || it == base.name + ".bak" || it == base.name + ".new" } == true
        }
        val existed = present()
        return try {
            target.openRead().use { input ->
                val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                InputStreamReader(input, decoder).buffered().use { it.readText() }
            }
        }
        catch (error: FileNotFoundException) {
            if (existed || present()) throw IOException("Penyimpanan ada tetapi tidak dapat dibaca", error)
            null
        }
    }

    private fun verifyMigrationArchive(metadata: MigrationMetadata) {
        if (metadata.archiveSha256 != null && verifiedArchive()?.digest != metadata.archiveSha256) throw IOException("Arsip migrasi hilang, berubah, atau tidak dapat diverifikasi")
    }

    private data class Archive(val raw: String, val digest: String, val values: Map<String, String>)
    private fun verifiedArchive(): Archive? {
        val raw = readAtomic(archive) ?: return null
        if (raw.any { it.code > 127 }) throw IOException("Envelope arsip bukan ASCII asli")
        val root = FinancialJson.parse(raw).obj("archive")
        root.only(setOf("archiveVersion", "payloadSha256", "payload"), "archive")
        if (integer(root.required("archiveVersion", "archive"), "archive.archiveVersion", 1, Long.MAX_VALUE) != 1L) throw IOException("Versi arsip tidak didukung")
        val payload = root.required("payload", "archive").text("archive.payload")
        if (payload.any { it.code > 127 }) throw IOException("Payload arsip bukan ASCII asli")
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it.toInt() and 255) }
        if (digest != root.required("payloadSha256", "archive").text("archive.payloadSha256")) throw IOException("Integritas arsip tidak sesuai")
        val capture = FinancialJson.parse(payload).obj("capture")
        capture.only(setOf("version", "origin", "capturedAtEpochMillis", "values"), "capture")
        if (integer(capture.required("version", "capture"), "capture.version", 1, Long.MAX_VALUE) != 1L || capture.required("origin", "capture").text("capture.origin") != "https://localhost") throw IOException("Asal arsip tidak sesuai")
        integer(capture.required("capturedAtEpochMillis", "capture"), "capture.capturedAtEpochMillis", 1, 9_007_199_254_740_991L)
        val values = linkedMapOf<String, String>()
        capture.required("values", "capture").array("capture.values").forEachIndexed { index, entry ->
            val pair = entry.array("capture.values[$index]")
            if (pair.size != 2) throw IOException("Pasangan arsip tidak lengkap")
            val key = pair[0].text("capture.values[$index][0]")
            if (values.put(key, pair[1].text("capture.values[$index][1]")) != null) throw IOException("Kunci arsip duplikat")
        }
        return Archive(raw, digest, values)
    }

    private fun syncDirectory(directory: File) {
        val descriptor = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
        try {
            if (!OsConstants.S_ISDIR(Os.fstat(descriptor).st_mode)) throw IOException("Lokasi sinkronisasi bukan direktori")
            Os.fsync(descriptor)
        } finally { Os.close(descriptor) }
    }
}
