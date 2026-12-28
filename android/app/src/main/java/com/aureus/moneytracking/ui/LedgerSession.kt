package com.aureus.moneytracking.ui

import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.ReminderScheduler
import com.aureus.moneytracking.contract.WriteResult
import com.aureus.moneytracking.storage.LocalStorage
import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class LocalClock(val now: Instant = Instant.now(), val zone: ZoneId = ZoneId.systemDefault()) {
    val month: YearMonth get() = YearMonth.from(now.atZone(zone))
    fun untilMidnight(): Long {
        val midnight = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        return Duration.between(now, midnight).toMillis().coerceAtLeast(1)
    }
}

internal data class LedgerFrame(
    val ledger: LedgerState = LedgerState.Loading,
    val clock: LocalClock = LocalClock(),
    val blocked: List<String> = emptyList(),
    val warning: String? = null,
)

/** Serialize the whole handoff, not just disk writes. A gate must never cause alarm cleanup. */
internal class LedgerSession(
    private val repository: LedgerRepository,
    private val reminders: ReminderScheduler,
    private val storage: LocalStorage? = null,
    private val clock: () -> LocalClock = { LocalClock() },
) {
    private val ordering = Mutex()
    private var frame = LedgerFrame()

    suspend fun refresh(retry: Boolean = false): LedgerFrame = ordering.withLock {
        // Returning from the document picker must not replace the exact Recovery object under review.
        if (frame.ledger === LedgerState.Loading || retry) repository.initialize()
        finish(reconcile = true)
    }

    suspend fun change(
        generation: String?,
        operation: suspend LedgerRepository.() -> WriteResult,
    ): Pair<LedgerFrame, WriteResult> = ordering.withLock {
        val before = repository.state.value as? LedgerState.Ready
        val result = if (generation != null && generation != before?.generation) {
            WriteResult.Rejected("Data telah diganti. Buka kembali formulir.")
        } else repository.operation()
        val current = repository.state.value
        if (result is WriteResult.Rejected) {
            frame = frame.copy(ledger = current)
        } else if (current is LedgerState.Ready && before != null && current.generation == before.generation &&
            (current.snapshot.showStreak != before.snapshot.showStreak || current.snapshot.theme != before.snapshot.theme)) {
            // Display preferences belong in the folder copy but cannot change alarms or payment dates.
            storage?.schedule(current, frame.clock.zone)
            frame = frame.copy(ledger = current)
        } else {
            val ready = current as? LedgerState.Ready
            finish(reconcile = before == null || ready == null || ready.generation != before.generation ||
                ready.snapshot.subscriptions != before.snapshot.subscriptions || frame.warning != null)
        }
        frame to result
    }

    private suspend fun finish(reconcile: Boolean): LedgerFrame {
        val time = clock()
        val ready = repository.state.value as? LedgerState.Ready
        val previous = frame.ledger as? LedgerState.Ready
        var blocked = if (ready != null && ready.generation == previous?.generation) frame.blocked else emptyList()
        var warning: String? = null
        if (reconcile && ready != null) {
            when (val renewals = repository.reconcile(time.now, time.zone)) {
                is WriteResult.Committed -> blocked = renewals.blockedSubscriptionIds
                is WriteResult.Rejected -> warning = "Perpanjangan belum selesai. ${renewals.message}"
            }
        }
        val current = repository.state.value
        if (current is LedgerState.Ready) {
            storage?.schedule(current, time.zone)
            try {
                reminders.sync(current.snapshot, time.now, time.zone)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val delivery = "Jadwal pengingat belum dapat dipastikan. Pengingat yang terlewat mungkin tidak terkirim."
                warning = listOfNotNull(warning, delivery).joinToString("\n")
            }
        }
        frame = LedgerFrame(current, time, blocked, warning)
        return frame
    }
}
