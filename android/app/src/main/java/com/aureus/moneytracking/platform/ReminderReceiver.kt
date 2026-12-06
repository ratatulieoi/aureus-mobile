package com.aureus.moneytracking.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderCoordinator.ACTION) return
        val key = intent.getStringExtra(ReminderCoordinator.KEY) ?: return
        ReminderBroadcast.run(this, context) { ReminderCoordinator.deliverLocked(it, key) }
    }
}

internal object ReminderBroadcast {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deadlines = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "aureus-broadcast-deadline").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }

    fun run(receiver: BroadcastReceiver, context: Context, operation: suspend (Context) -> Unit) {
        val pending = receiver.goAsync()
        val application = context.applicationContext
        val finished = AtomicBoolean()
        fun finish() { if (finished.compareAndSet(false, true)) pending.finish() }
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // Leave 3 seconds of the usual 10-second broadcast budget for dispatch and finish.
                withTimeout(7_000L) {
                    if (LegacyNotificationCleanup.unlocked(application)) {
                        ReminderCoordinator.mutex.withLock { operation(application) }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                ReminderCoordinator.backgroundFailure.set(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Never wait for the coordinator or disk in the failure path.
                ReminderCoordinator.backgroundFailure.set(true)
            } finally {
                finish()
            }
        }
        // Coroutine cancellation cannot interrupt a blocked filesystem/Binder call. Finish independently
        // after 8 seconds, including IO dispatcher queueing, and cancel later side effects cooperatively.
        val deadline = deadlines.schedule({
            ReminderCoordinator.backgroundFailure.set(true)
            finish()
            task.cancel()
        }, 8L, TimeUnit.SECONDS)
        task.invokeOnCompletion { deadline.cancel(false); finish() }
        task.start()
    }
}
