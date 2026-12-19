package com.aureus.moneytracking.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.WriteResult
import com.aureus.moneytracking.platform.AndroidReminderScheduler
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import com.aureus.moneytracking.storage.LocalStorage
import com.aureus.moneytracking.ui.dock.DockTab
import java.time.YearMonth
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal data class ShellState(
    val frame: LedgerFrame = LedgerFrame(),
    val navigation: Navigation? = null,
    val busy: Boolean = false,
    val failure: String? = null,
    val pendingStreak: Boolean? = null,
)

internal class AureusViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val session = LedgerSession(LedgerRepositoryFactory.create(application), AndroidReminderScheduler(application), LocalStorage.get(application))
    private val mutable = MutableStateFlow(ShellState())
    val state = mutable.asStateFlow()
    private val messages = Channel<Feedback>(Channel.CONFLATED)
    val commits = messages.receiveAsFlow()
    private var current: ShellState
        get() = mutable.value
        set(value) {
            if (value.navigation != current.navigation) saved["navigation"] = value.navigation
            mutable.value = value
        }

    fun refresh() {
        viewModelScope.launch {
            publish(session.refresh())
        }
    }

    private fun publish(frame: LedgerFrame) {
        val ready = frame.ledger as? LedgerState.Ready
        val navigation = ready?.let {
            val previous = current.navigation ?: saved.get<Navigation>("navigation")
            previous?.takeIf { it.generation == ready.generation } ?: Navigation(ready.generation)
        }
        current = current.copy(frame = frame, navigation = navigation,
            pendingStreak = current.pendingStreak.takeIf { navigation?.generation == current.navigation?.generation })
    }

    fun dismissFailure() { current = current.copy(failure = null) }

    private fun navigateTo(next: Navigation, fromDock: Boolean = false) {
        val old = current.navigation ?: return
        current = current.copy(navigation = next)
        if (old.screenKey != next.screenKey) {
            val cue = when {
                fromDock -> Cue.Dock
                next.stack.size < old.stack.size -> Cue.Back
                next.stack.size == old.stack.size && next.tab.ordinal < old.tab.ordinal -> Cue.Back
                else -> Cue.Page
            }
            messages.trySend(Feedback("", cue))
        }
    }

    fun select(tab: DockTab, fromDock: Boolean) {
        val navigation = current.navigation ?: return
        if (!current.busy) navigateTo(navigation.select(tab), fromDock)
    }

    /** Bind callbacks to the screen which opened the form, including delayed Android permission results. */
    fun actions(origin: Navigation?): AppActions = object : AppActions {
        private fun active(): Boolean = current.navigation?.generation == origin?.generation &&
            current.navigation?.screenKey == origin?.screenKey

        private fun navigate(change: Navigation.() -> Navigation) {
            val navigation = current.navigation ?: return
            if (!current.busy && active()) navigateTo(navigation.change())
        }

        override fun back() = navigate { this.back() }
        override fun closeSavedTransaction() {
            val navigation = current.navigation ?: return
            // The commit supplies the confirmation sound, so don't also emit a back cue.
            if (!current.busy && active()) current = current.copy(navigation = navigation.back())
        }
        override fun open(page: Page) = navigate { this.open(page) }
        override fun entry(request: EntryRequest) = navigate { this.entry(request) }
        override fun showHistory(query: HistoryQuery) = navigate { drill(query, this@AureusViewModel.current.frame.clock.month) }
        override fun setHistory(query: HistoryQuery) = navigate { filter(query, this@AureusViewModel.current.frame.clock.month) }
        override fun setReportMonth(month: YearMonth) = navigate { report(month) }
        override fun setPeriod(period: LedgerPeriod) = navigate { this.period(period) }
        override fun setActiveType(type: TransactionType) = navigate { copy(activeType = type) }
        override fun setShowStreak(value: Boolean) {
            val generation = origin?.generation ?: return
            if (!active() || current.busy) return
            val saving = current.pendingStreak != null
            current = current.copy(pendingStreak = value)
            messages.trySend(Feedback("", Cue.Switch))
            if (saving) return
            // Show the chosen chart immediately. If taps overlap a write, persist the latest choice next.
            viewModelScope.launch {
                while (current.navigation?.generation == generation) {
                    val target = current.pendingStreak ?: break
                    val (frame, result) = session.change(generation) { setShowStreak(target, generation) }
                    publish(frame)
                    if (result is WriteResult.Rejected) {
                        current = current.copy(pendingStreak = null, failure = result.message)
                        break
                    }
                    if (current.pendingStreak == target) current = current.copy(pendingStreak = null)
                }
            }
        }

        override fun retry() {
            if (!active() || current.busy) return
            current = current.copy(busy = true)
            viewModelScope.launch {
                publish(session.refresh(retry = true))
                current = current.copy(busy = false)
            }
        }

        override fun write(
            success: String,
            onCommitted: () -> Unit,
            transactionSave: Boolean,
            change: suspend LedgerRepository.(String) -> WriteResult,
        ) {
            val generation = origin?.generation ?: return
            submit(success, generation, onCommitted, transactionSave) { change(generation) }
        }

        override fun restore(preview: BackupPreview, expected: LedgerState) =
            submit("Cadangan dipulihkan") { this.restore(preview, expected) }

        private fun submit(
            success: String,
            generation: String? = null,
            onCommitted: () -> Unit = {},
            transactionSave: Boolean = false,
            operation: suspend LedgerRepository.() -> WriteResult,
        ) {
            if (current.busy || !active()) return
            current = current.copy(busy = true, failure = null)
            viewModelScope.launch {
                val before = (current.frame.ledger as? LedgerState.Ready)?.snapshot
                val (frame, result) = session.change(generation, operation)
                publish(frame)
                current = current.copy(busy = false)
                when (result) {
                    is WriteResult.Rejected -> current = current.copy(failure = result.message)
                    is WriteResult.Committed -> {
                        if (active()) onCommitted()
                        val after = (frame.ledger as? LedgerState.Ready)?.snapshot
                        if (after != null && (success.isNotEmpty() || before?.soundEnabled != after.soundEnabled)) {
                            messages.send(feedback(before.takeIf { generation != null }, after, success, transactionSave))
                        }
                    }
                }
            }
        }
    }
}
