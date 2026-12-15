package com.aureus.moneytracking.storage

import android.content.Context
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.*
import com.aureus.moneytracking.migration.LegacyMigration
import com.aureus.moneytracking.migration.LegacyWebSnapshot
import com.aureus.moneytracking.migration.readCurrentLegacyValues
import com.aureus.moneytracking.migration.readLegacyWebStorage
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class AtomicLedgerRepository(
    private val files: LedgerFiles,
    private val capture: suspend () -> LegacyWebSnapshot,
    private val probe: suspend () -> Map<String, String>,
) : LedgerRepository {
    constructor(context: Context) : this(
        LedgerFiles(File(context.noBackupFilesDir, "aureus")),
        { readLegacyWebStorage(context) },
        { readCurrentLegacyValues(context) },
    )

    private val mutex = Mutex()
    private val mutableState = MutableStateFlow<LedgerState>(LedgerState.Loading)
    override val state: StateFlow<LedgerState> = mutableState.asStateFlow()
    private var current: NativeLedger? = null
    private var pending: NativeLedger? = null
    private var revision: DiskRevision? = null

    override suspend fun initialize(allowLegacyMigration: Boolean): Unit = withContext(Dispatchers.IO) {
        // A receiver cannot wait for a foreground WebView probe to finish.
        if (allowLegacyMigration) mutex.lock() else if (!mutex.tryLock()) return@withContext
        try {
            val previous = state.value
            if (previous is LedgerState.Ready || previous is LedgerState.MigrationReview) return@withContext
            if (!allowLegacyMigration && previous is LedgerState.Recovery) return@withContext
            mutableState.value = LedgerState.Loading
            revision = null
            open(allowLegacyMigration)
        } catch (error: CancellationException) {
            recovery("Pembukaan data dibatalkan. Coba lagi.")
            throw error
        } catch (_: Exception) {
            recovery("Data tidak dapat diverifikasi. Coba lagi atau pulihkan cadangan. Data lama tidak dihapus.")
        } catch (_: OutOfMemoryError) {
            recovery("Memori tidak cukup untuk membuka data. Tutup aplikasi lain lalu coba lagi.")
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun open(allowLegacyMigration: Boolean) {
        val initial = files.revision()
        revision = initial
        val saved = files.readLedger()?.let(NativeLedgerCodec::decode)
        if (saved == null && (initial.established || initial.ledger != null)) throw IOException()
        if (saved?.generation == null && initial.archive?.ambiguous == true) throw IOException()
        if (saved != null) {
            val archive = saved.migration.archiveSha256?.let { digest ->
                files.readArchive()?.takeIf { it.digest == digest } ?: throw IOException()
            }
            if (saved.generation != null) {
                verifyDisk()
                publish(saved)
                return
            }
            if (allowLegacyMigration) {
                upgradeFirstSchema(saved, archive)
                return
            }
        } else if (allowLegacyMigration) {
            val archive = captureArchive()
            val candidate = LegacyMigration.prepare(archive.values, ZoneId.systemDefault())
            val native = NativeLedger(candidate.snapshot, MigrationMetadata(candidate.source, archive.digest))
            if (candidate.notices.isNotEmpty()) {
                pending = native
                mutableState.value = LedgerState.MigrationReview(candidate.source, candidate.notices)
            } else commit(native)
            return
        }
        recovery("Buka Aureus untuk menyelesaikan migrasi sebelum menjalankan pengingat.")
    }

    private suspend fun captureArchive(): LegacyArchive {
        val before = checkNotNull(revision)
        if (before.ledger != null) throw IOException()
        val captured = capture()
        if (captured.archiveFile.canonicalFile != files.archive.canonicalFile) throw IOException()
        val after = files.revision()
        // The reader may promote a lone AtomicFile backup to the base without changing its bytes.
        val previous = before.archive
        val promoted = previous?.backup != null && previous.base == null && previous.pending == null &&
            after.archive == ArchiveRevision(previous.backup, null, null)
        if (after.ledger != null || after.established || previous != null && previous != after.archive && !promoted) throw IOException()
        revision = after
        val archive = files.readArchive() ?: throw IOException()
        if (archive.values != captured.values) throw IOException()
        verifyDisk()
        return archive
    }

    private suspend fun upgradeFirstSchema(saved: NativeLedger, archive: LegacyArchive?) {
        val live = probe()
        fun ledgerData(values: Map<String, String>) = values.filterKeys {
            it.startsWith("aureusLedgerV") || it == "transactions" || it == "subscriptions"
        }
        // Schema 1 accepted native edits after archiving the web data.
        // A changed web ledger can therefore be a second, independent history.
        val webLedger = ledgerData(live)
        if (webLedger.isNotEmpty() && webLedger != ledgerData(archive?.values.orEmpty())) {
            recovery("Data aplikasi lama berbeda dari data perangkat. Kedua sumber disimpan. Periksa cadangan sebelum mengganti data.")
            return
        }
        val theme = when (live["theme"] ?: archive?.values?.get("theme")) {
            "light" -> ThemeMode.LIGHT
            "dark" -> ThemeMode.DARK
            else -> ThemeMode.SYSTEM
        }
        commit(NativeLedger(saved.snapshot.copy(theme = theme), saved.migration), replacement = true)
    }

    override suspend fun acceptMigration(expected: LedgerState.MigrationReview): WriteResult = lockedWrite {
        val candidate = pending
        if (state.value !== expected || candidate == null) return@lockedWrite stale()
        try {
            verifyDisk()
            if (captureArchive().digest != candidate.migration.archiveSha256) throw IOException()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            recovery("Sumber migrasi tidak dapat diverifikasi lagi. Coba buka ulang sebelum melanjutkan.")
            return@lockedWrite stale()
        }
        commit(candidate)
    }

    override suspend fun readLegacyArchive(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val archive = files.readArchive()
                val digest = (current ?: pending)?.migration?.archiveSha256
                if (digest != null && archive?.digest != digest) throw IOException()
                archive?.raw
            } catch (_: Exception) {
                throw IOException("Arsip migrasi tidak dapat diverifikasi.")
            } catch (_: OutOfMemoryError) {
                throw IOException("Memori tidak cukup untuk membaca arsip migrasi.")
            }
        }
    }

    override suspend fun restore(preview: BackupPreview, expected: LedgerState): WriteResult = lockedWrite {
        if (expected === LedgerState.Loading || state.value !== expected || revision == null) return@lockedWrite stale()
        if (!NativeLedgerCodec.supportsBackup(preview.version)) invalid("backup.version", "versi cadangan tidak didukung")
        val decoded = FinancialJson.validateSnapshot(preview.snapshot)
        val theme = if (preview.version == BACKUP_VERSION) decoded.theme else (current ?: pending)?.snapshot?.theme ?: decoded.theme
        val snapshot = decoded.copy(notificationPreferences = NotificationPreferences(false), theme = theme)
        verifyDisk()
        val digest = if (expected is LedgerState.Recovery) {
            // A confirmed replacement can detach an unreadable archive without selecting or modifying any file.
            try { files.readArchive()?.digest } catch (_: Exception) { null }
        } else (current ?: pending)?.migration?.archiveSha256
        val metadata = MigrationMetadata("backup:${preview.version}", digest)
        commit(NativeLedger(snapshot, metadata), replacement = true, recoveryRestore = expected is LedgerState.Recovery)
    }

    override suspend fun reconcile(now: Instant, zone: ZoneId): WriteResult = lockedWrite {
        val value = current ?: return@lockedWrite stale()
        verifyDisk()
        val result = SubscriptionEngine.reconcile(value.snapshot, now, zone)
        if (result.snapshot == value.snapshot) WriteResult.Committed(result.blocked)
        else commit(value.copy(snapshot = result.snapshot), result.blocked)
    }

    override suspend fun addTransaction(draft: TransactionDraft, generation: String) = mutate(generation) { snapshot ->
        val row = snapshot.transaction(draft, null)
        snapshot.prependTransaction(row)
    }

    override suspend fun updateTransaction(id: String, draft: TransactionDraft, generation: String) = mutate(generation) { snapshot ->
        val updated = snapshot.transaction(draft, snapshot.findTransaction(id))
        snapshot.copy(transactions = snapshot.transactions.map { if (it.id == id) updated else it })
    }

    private fun LedgerSnapshot.transaction(draft: TransactionDraft, original: Transaction?): Transaction {
        Categories.validateDraft(draft, categories, original)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val date = CalendarDates.manual(draft, original, now, zone)
        return Transaction(
            original?.id ?: freshId("tx") { id -> transactions.any { it.id == id } },
            draft.type, draft.amount, draft.category.jsTrim(), draft.description.jsTrim(), date,
            draft.accountId, draft.toAccountId, draft.fee,
            recordedOn = when {
                draft.type == TransactionType.TRANSFER -> null
                original != null -> original.recordedOn
                else -> now.atZone(zone).toLocalDate()
            },
            subscriptionId = original?.subscriptionId,
        )
    }

    private fun LedgerSnapshot.findTransaction(id: String) = transactions.find { it.id == id }
        ?: invalid("id", "transaksi tidak ditemukan")

    override suspend fun deleteTransaction(id: String, generation: String) = mutate(generation) { snapshot ->
        snapshot.copy(transactions = snapshot.transactions - snapshot.findTransaction(id))
    }

    override suspend fun pinTransaction(id: String, generation: String) = mutate(generation) { snapshot ->
        val row = snapshot.findTransaction(id)
        val category = row.category ?: invalid("category", "Pilih kategori sebelum menyimpan favorit.")
        snapshot.pin(TransactionTemplate("", row.type, row.amount, category, row.description, row.accountId, row.toAccountId, row.fee))
    }

    override suspend fun pinDraft(draft: TransactionDraft, generation: String) = mutate(generation) { snapshot ->
        Categories.validateDraft(draft, snapshot.categories, null)
        snapshot.pin(TransactionTemplate("", draft.type, draft.amount, draft.category, draft.description, draft.accountId, draft.toAccountId, draft.fee))
    }

    private fun LedgerSnapshot.pin(draft: TransactionTemplate): LedgerSnapshot {
        if (templates.any { it.copy(id = "") == draft }) invalid("template", "transaksi sudah ada di favorit")
        val pin = draft.copy(id = freshId("pin") { key -> templates.any { it.id == key } })
        return copy(templates = templates + pin)
    }

    override suspend fun deleteTemplate(id: String, generation: String) = mutate(generation) { snapshot ->
        if (snapshot.templates.none { it.id == id }) invalid("id", "favorit tidak ditemukan")
        snapshot.copy(templates = snapshot.templates.filterNot { it.id == id })
    }

    override suspend fun addCategory(type: TransactionType, name: String, generation: String) = mutate(generation) {
        it.copy(categories = Categories.add(it.categories, type, name))
    }

    override suspend fun saveCategory(
        type: TransactionType, oldName: String?, name: String, icon: String, generation: String,
    ) = mutate(generation) { Categories.save(it, type, oldName, name, icon) }

    override suspend fun removeCategory(type: TransactionType, name: String, generation: String) = mutate(generation) { snapshot ->
        val names = Categories.list(snapshot.categories, type)
        if (name !in names) invalid("category", "kategori tidak ditemukan")
        if (type == TransactionType.EXPENSE && snapshot.budgets.any { it.category == name }) {
            invalid("category", "hapus anggaran kategori ini terlebih dahulu")
        }
        snapshot.copy(
            categories = Categories.replace(snapshot.categories, type, names - name),
            transactions = snapshot.transactions.map { row ->
                if (row.type == type && row.category == name) row.copy(category = null) else row
            },
        )
    }

    override suspend fun addAccount(name: String, openingBalance: Long, generation: String) = mutate(generation) { snapshot ->
        val id = freshId("account") { key -> snapshot.accounts.any { it.id == key } }
        snapshot.copy(accounts = snapshot.accounts + MoneyAccount(id, name.jsTrim(), openingBalance))
    }

    override suspend fun updateAccount(account: MoneyAccount, generation: String) = mutate(generation) { snapshot ->
        if (snapshot.accounts.none { it.id == account.id }) invalid("id", "akun tidak ditemukan")
        val updated = account.copy(name = account.name.jsTrim())
        snapshot.copy(accounts = snapshot.accounts.map { if (it.id == account.id) updated else it })
    }

    override suspend fun deleteAccount(id: String, generation: String) = mutate(generation) { snapshot ->
        if (id == DEFAULT_ACCOUNT_ID) invalid("id", "akun utama tidak dapat dihapus")
        if (snapshot.accounts.none { it.id == id }) invalid("id", "akun tidak ditemukan")
        if (snapshot.transactions.any { it.accountId == id || it.toAccountId == id } ||
            snapshot.templates.any { it.accountId == id || it.toAccountId == id } ||
            snapshot.subscriptions.any { it.accountId == id }
        ) invalid("id", "akun masih dipakai oleh transaksi, favorit, atau langganan")
        snapshot.copy(accounts = snapshot.accounts.filterNot { it.id == id })
    }

    override suspend fun setBudget(budget: CategoryBudget, generation: String) = mutate(generation) { snapshot ->
        val budgets = snapshot.budgets.toMutableList()
        val index = budgets.indexOfFirst { it.category == budget.category }
        if (index < 0) budgets.add(budget) else budgets[index] = budget
        snapshot.copy(budgets = budgets)
    }

    override suspend fun deleteBudget(category: String, generation: String) = mutate(generation) { snapshot ->
        if (snapshot.budgets.none { it.category == category }) invalid("category", "anggaran tidak ditemukan")
        snapshot.copy(budgets = snapshot.budgets.filterNot { it.category == category })
    }

    override suspend fun setMonthStartDay(day: Int, generation: String) = mutate(generation) { it.copy(monthStartDay = day) }

    override suspend fun setTheme(theme: ThemeMode, generation: String) = mutate(generation) { it.copy(theme = theme) }

    override suspend fun setCheckIn(day: LocalDate, checked: Boolean, generation: String) = mutate(generation) { snapshot ->
        if (day != LocalDate.now()) invalid("day", "hanya hari ini yang dapat ditandai")
        if (checked && snapshot.transactions.any { it.recordedOn == day }) invalid("day", "transaksi hari ini sudah tercatat")
        snapshot.copy(checkIns = if (checked) snapshot.checkIns + day else snapshot.checkIns - day)
    }

    override suspend fun setSoundEnabled(enabled: Boolean, generation: String) = mutate(generation) { it.copy(soundEnabled = enabled) }

    override suspend fun setCloudMotion(enabled: Boolean, generation: String) = mutate(generation) { it.copy(cloudMotion = enabled) }

    override suspend fun setDailyReminder(enabled: Boolean, generation: String) = mutate(generation) { it.copy(dailyReminder = enabled) }

    override suspend fun setShowStreak(enabled: Boolean, generation: String) = mutate(generation) { it.copy(showStreak = enabled) }

    override suspend fun addSubscription(draft: SubscriptionDraft, generation: String) = mutate(generation) { snapshot ->
        val id = freshId("sub") { key -> snapshot.subscriptions.any { it.id == key } }
        SubscriptionEngine.add(snapshot, draft, id, now = Instant.now(), zone = ZoneId.systemDefault())
    }

    override suspend fun updateSubscription(subscription: Subscription, generation: String) = mutate(generation) {
        SubscriptionEngine.update(it, subscription)
    }

    override suspend fun renewSubscription(id: String, generation: String) = mutate(generation) {
        SubscriptionEngine.renew(it, id, Instant.now(), ZoneId.systemDefault())
    }

    override suspend fun deleteSubscription(id: String, generation: String) = mutate(generation) {
        SubscriptionEngine.delete(it, id)
    }

    override suspend fun setSubscriptionOrder(ids: List<String>, manual: Boolean, generation: String) = mutate(generation) { snapshot ->
        val byId = snapshot.subscriptions.associateBy { it.id }
        if (ids.size != byId.size || ids.toSet() != byId.keys) invalid("subscriptions", "Daftar langganan berubah. Buka kembali urutan.")
        snapshot.copy(subscriptions = ids.map(byId::getValue), manualOrder = manual)
    }

    override suspend fun reorderSubscriptions(activeId: String, overId: String, generation: String) = mutate(generation) {
        SubscriptionEngine.reorder(it, activeId, overId).copy(manualOrder = true)
    }

    override suspend fun addNotification(draft: NotificationDraft, generation: String) = mutate(generation) { snapshot ->
        val id = freshId("note") { key -> snapshot.notifications.any { it.id == key } }
        SubscriptionEngine.addNotification(snapshot, id, draft)
    }

    override suspend fun updateNotification(id: String, draft: NotificationDraft, generation: String) = mutate(generation) {
        SubscriptionEngine.updateNotification(it, id, draft)
    }

    override suspend fun deleteNotification(id: String, generation: String) = mutate(generation) {
        SubscriptionEngine.deleteNotification(it, id)
    }

    override suspend fun setNotificationsEnabled(enabled: Boolean, generation: String) = mutate(generation) {
        it.copy(notificationPreferences = NotificationPreferences(enabled))
    }

    private fun freshId(prefix: String, taken: (String) -> Boolean): String {
        repeat(32) {
            val id = "${prefix}_${UUID.randomUUID()}"
            if (!taken(id)) return id
        }
        invalid("id", "gagal membuat ID unik")
    }

    private suspend fun mutate(generation: String, change: (LedgerSnapshot) -> LedgerSnapshot): WriteResult = lockedWrite {
        val value = current
        if (value == null || value.generation != generation) return@lockedWrite stale()
        val changed = change(value.snapshot)
        if (changed == value.snapshot) {
            verifyDisk()
            WriteResult.Committed()
        } else commit(value.copy(snapshot = changed))
    }

    private fun stale() = WriteResult.Rejected("Data berubah atau belum siap. Buka ulang sebelum melanjutkan.")

    private suspend fun lockedWrite(operation: suspend () -> WriteResult): WriteResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: BackupValidationException) {
                val recovery = state.value as? LedgerState.Recovery
                WriteResult.Rejected(recovery?.message ?: error.message ?: "Periksa kembali data yang dimasukkan.")
            } catch (_: Exception) {
                WriteResult.Rejected((state.value as? LedgerState.Recovery)?.message ?: "Perubahan tidak dapat disimpan.")
            } catch (_: OutOfMemoryError) {
                WriteResult.Rejected("Memori tidak cukup. Periksa data sebelum mencoba lagi.")
            }
        }
    }

    private fun verifyDisk() {
        val actual = try { files.revision() } catch (_: Exception) { null }
        if (actual == null || actual != revision) {
            revision = null
            recovery("Penyimpanan berubah atau tidak dapat dibaca. Coba buka ulang. Data tidak ditimpa.")
            throw IOException()
        }
    }

    private suspend fun commit(
        value: NativeLedger,
        blocked: List<String> = emptyList(),
        replacement: Boolean = false,
        recoveryRestore: Boolean = false,
    ): WriteResult {
        val expected = checkNotNull(revision)
        val frozen = value.copy(snapshot = FinancialJson.validateSnapshot(value.snapshot))
        val encoded = NativeLedgerCodec.encode(frozen)
        if (NativeLedgerCodec.decode(encoded) != frozen) throw IOException()
        currentCoroutineContext().ensureActive()
        try {
            // Keep the previous bytes until a replacement passes its final reread. Retain unknown recovery data.
            val previous = if (replacement) files.preservePrevious(expected) else null
            val written = files.replace(encoded, expected)
            val reread = files.readLedger() ?: throw IOException()
            if (reread != encoded || NativeLedgerCodec.decode(reread) != frozen) throw IOException()
            if (!recoveryRestore) previous?.delete()
            revision = written
            publish(frozen)
            return WriteResult.Committed(immutable(blocked))
        } catch (failure: Throwable) {
            // A failed fsync or verification can follow a successful rename. Never invite a blind retry.
            revision = null
            recovery("Hasil penyimpanan belum dapat dipastikan. Buka ulang dan periksa data sebelum mencoba lagi.")
            throw failure
        }
    }

    private fun publish(value: NativeLedger) {
        current = value
        pending = null
        mutableState.value = LedgerState.Ready(value.snapshot, checkNotNull(value.generation))
    }

    private fun recovery(message: String) {
        current = null
        pending = null
        mutableState.value = LedgerState.Recovery(message, emptyList())
    }
}
