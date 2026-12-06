package com.aureus.moneytracking.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.TransactionDraft
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.WriteResult
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.platform.AndroidReminderScheduler
import com.aureus.moneytracking.platform.BackupFiles
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AureusViewModel(private val repository: LedgerRepository, context: Context) : ViewModel() {
    private val preferences = context.applicationContext.getSharedPreferences("aureus-appearance", Context.MODE_PRIVATE)
    private val scheduler = AndroidReminderScheduler(context.applicationContext)
    private val files = BackupFiles(context.applicationContext)
    private val operations = Mutex()
    private var initialized = false
    private var lastSyncAttempt: LedgerSnapshot? = null
    private var midnightJob: Job? = null
    private var refreshJob: Job? = null
    val ledger = repository.state
    private val _entry = MutableStateFlow<EntryRequest?>(null)
    internal val entry = _entry.asStateFlow()
    internal fun openEntry(request: EntryRequest) { _error.value = null; _entry.value = request }
    internal fun closeEntry() { _entry.value = null; _error.value = null }
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val messages = Channel<String>(Channel.BUFFERED)
    val message = messages.receiveAsFlow()
    private val _deliveryWarning = MutableStateFlow<String?>(null)
    val deliveryWarning = _deliveryWarning.asStateFlow()
    private val _renewalWarning = MutableStateFlow<String?>(null)
    val renewalWarning = _renewalWarning.asStateFlow()
    private val _preview = MutableStateFlow<BackupPreview?>(null)
    val preview = _preview.asStateFlow()
    private val _shareIntent = MutableStateFlow<Intent?>(null)
    val shareIntent = _shareIntent.asStateFlow()
    private val _now = MutableStateFlow(Instant.now())
    val now = _now.asStateFlow()
    private val _zone = MutableStateFlow(ZoneId.systemDefault())
    val zone = _zone.asStateFlow()
    private val _theme = MutableStateFlow(ThemeMode.entries.find { it.name == preferences.getString("mode", null) } ?: ThemeMode.SYSTEM)
    val theme = _theme.asStateFlow()

    init {
        viewModelScope.launch {
            repository.state.collect { state ->
                if (state is LedgerState.Ready) operations.withLock {
                    if (initialized) syncLatest()
                }
            }
        }
    }

    fun foreground() {
        refresh()
        midnightJob?.cancel()
        midnightJob = viewModelScope.launch {
            while (true) {
                val zone = ZoneId.systemDefault()
                val instant = Instant.now()
                val next = instant.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
                delay(java.time.Duration.between(instant, next).toMillis().coerceAtLeast(1L))
                refresh()
            }
        }
    }

    fun background() { midnightJob?.cancel(); midnightJob = null }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            operations.withLock {
                _now.value = Instant.now()
                _zone.value = ZoneId.systemDefault()
                try {
                    repository.initialize()
                    initialized = true
                    if (repository.state.value is LedgerState.Ready) {
                        when (val result = repository.reconcile(Instant.now(), ZoneId.systemDefault())) {
                            is WriteResult.Committed -> warnBlocked(result, clear = true)
                            is WriteResult.Rejected -> _renewalWarning.value = result.message
                        }
                        syncLatest(force = true)
                    }
                } catch (failure: Throwable) {
                    rethrowCancellation(failure)
                    messages.trySend("Data belum dapat dibuka. Coba lagi. ${failure.message.orEmpty()}")
                }
            }
        }
    }

    fun clearError() { _error.value = null }
    fun consumeShare() { _shareIntent.value = null }
    fun reportFileFailure() { messages.trySend("Berkas tidak dapat dibuka untuk dibagikan. Data tetap tersimpan.") }
    fun dismissPreview() { if (!_busy.value) _preview.value = null }

    fun save(id: String?, draft: TransactionDraft, onCommitted: () -> Unit) = write(
        action = { if (id == null) repository.addTransaction(draft) else repository.updateTransaction(id, draft) },
        success = "Catatan tersimpan.", onCommitted = onCommitted,
    )

    fun delete(id: String, onCommitted: () -> Unit) = write(
        action = { repository.deleteTransaction(id) }, success = "Catatan dihapus.", onCommitted = onCommitted,
    )

    fun addCategory(type: TransactionType, name: String, onCommitted: () -> Unit) = write(
        action = { repository.addCategory(type, name) }, success = "Kategori ditambahkan.", onCommitted = onCommitted,
    )

    fun removeCategory(type: TransactionType, name: String, onCommitted: () -> Unit) = write(
        action = { repository.removeCategory(type, name) }, success = "Kategori dihapus. Riwayat tetap utuh.", onCommitted = onCommitted,
    )

    fun acceptMigration() = write(action = { repository.acceptMigration() }, success = "Data lama berhasil dipindahkan.",
        reconcileAfterCommit = true)

    private fun write(action: suspend () -> WriteResult, success: String, onCommitted: () -> Unit = {},
        reconcileAfterCommit: Boolean = false) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            operations.withLock {
                try {
                    when (val result = action()) {
                        is WriteResult.Rejected -> _error.value = result.message
                        is WriteResult.Committed -> {
                            warnBlocked(result)
                            if (reconcileAfterCommit) {
                                try {
                                    when (val renewal = repository.reconcile(Instant.now(), ZoneId.systemDefault())) {
                                        is WriteResult.Committed -> warnBlocked(renewal, clear = true)
                                        is WriteResult.Rejected -> _renewalWarning.value = renewal.message
                                    }
                                } catch (failure: Throwable) {
                                    rethrowCancellation(failure)
                                    _renewalWarning.value = "Data migrasi sudah tersimpan, tetapi catatan otomatis belum diperbarui. Coba baca ulang. ${failure.message.orEmpty()}"
                                }
                            }
                            syncLatest()
                            onCommitted()
                            messages.trySend(success)
                        }
                    }
                } catch (failure: Throwable) {
                    rethrowCancellation(failure)
                    _error.value = "Perubahan belum tersimpan. ${failure.message.orEmpty()}"
                } finally { _busy.value = false }
            }
        }
    }

    private fun warnBlocked(result: WriteResult.Committed, clear: Boolean = false) {
        if (clear || result.blockedSubscriptionIds.isNotEmpty()) {
            _renewalWarning.value = result.blockedSubscriptionIds.takeIf { it.isNotEmpty() }?.let {
                "Pembaruan otomatis tertahan untuk ${it.size} langganan karena melewati batas 1.000 kejadian. Catatan dan tanggal pembayaran langganan tersebut tidak diubah."
            }
        }
    }

    private suspend fun syncLatest(force: Boolean = false): Boolean {
        val snapshot = (repository.state.value as? LedgerState.Ready)?.snapshot ?: return false
        if (!force && lastSyncAttempt == snapshot) return _deliveryWarning.value == null
        lastSyncAttempt = snapshot
        return try {
            scheduler.sync(snapshot, Instant.now(), ZoneId.systemDefault())
            _deliveryWarning.value = null
            true
        } catch (failure: Throwable) {
            rethrowCancellation(failure)
            _deliveryWarning.value = "Pengingat belum berhasil diselaraskan. ${failure.message.orEmpty()}"
            false
        }
    }

    fun retryDelivery() {
        viewModelScope.launch { operations.withLock { syncLatest(force = true) } }
    }

    fun importIntent(): Intent = files.importIntent()

    fun readBackup(uri: Uri) {
        if (_busy.value) return
        _error.value = null
        _busy.value = true
        viewModelScope.launch {
            try {
                _preview.value = withContext(Dispatchers.IO) { BackupCodec.decode(files.read(uri)) }
            } catch (failure: Throwable) {
                rethrowCancellation(failure)
                messages.trySend("Backup tidak dapat dibaca. Data saat ini tidak diubah. ${failure.message.orEmpty()}")
            } finally { _busy.value = false }
        }
    }

    fun restore() {
        val preview = _preview.value ?: return
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            operations.withLock {
                try {
                    when (val result = repository.restore(preview)) {
                        is WriteResult.Rejected -> _error.value = result.message
                        is WriteResult.Committed -> {
                            _preview.value = null
                            lastSyncAttempt = null
                            val cancelled = syncLatest(force = true)
                            messages.trySend(if (cancelled) "Backup dipulihkan. Pengiriman pengingat dinonaktifkan." else
                                "Backup sudah tersimpan, tetapi pembatalan pengingat belum berhasil. Tekan Coba lagi pada peringatan pengingat.")
                        }
                    }
                } catch (failure: Throwable) {
                    rethrowCancellation(failure)
                    _error.value = "Backup belum dipulihkan. Data sebelumnya tetap digunakan. ${failure.message.orEmpty()}"
                } finally { _busy.value = false }
            }
        }
    }

    fun exportBackup() = share {
        val snapshot = (repository.state.value as? LedgerState.Ready)?.snapshot
            ?: throw IllegalStateException("Data belum siap.")
        files.shareBackup(snapshot)
    }

    fun exportArchive() = share {
        val raw = repository.readLegacyArchive() ?: throw IllegalStateException("Arsip migrasi belum tersedia.")
        files.shareArchive(raw)
    }

    private fun share(action: suspend () -> Intent) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try { _shareIntent.value = action() }
            catch (failure: Throwable) {
                rethrowCancellation(failure)
                messages.trySend("Berkas belum dapat disiapkan. ${failure.message.orEmpty()}")
            } finally { _busy.value = false }
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch {
            operations.withLock {
                try {
                    val saved = withContext(Dispatchers.IO) { preferences.edit().putString("mode", mode.name).commit() }
                    if (saved) _theme.value = mode else messages.trySend("Pilihan tampilan belum tersimpan. Coba lagi.")
                } catch (failure: Throwable) {
                    rethrowCancellation(failure)
                    messages.trySend("Pilihan tampilan belum tersimpan. Coba lagi.")
                }
            }
        }
    }

    private fun rethrowCancellation(failure: Throwable) {
        if (failure is CancellationException) throw failure
        if (failure is VirtualMachineError && failure !is OutOfMemoryError) throw failure
        if (failure is ThreadDeath || failure is LinkageError) throw failure
    }
}
