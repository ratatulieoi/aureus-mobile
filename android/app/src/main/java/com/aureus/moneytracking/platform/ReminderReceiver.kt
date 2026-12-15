package com.aureus.moneytracking.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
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
        val token = intent.getStringExtra(ReminderCoordinator.TOKEN)
        ReminderBroadcast.run(this, context) {
            if (key == DailyReminder.KEY) DailyReminder.deliver(it, token)
            else ReminderCoordinator.deliverLocked(it, key, token)
        }
    }
}

internal object ReminderBroadcast {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deadlines = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "aureus-broadcast-deadline").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }

    fun run(receiver: BroadcastReceiver, context: Context, operation: suspend (Context) -> Unit) {
        val start = SystemClock.elapsedRealtime()
        val pending = receiver.goAsync()
        val application = context.applicationContext
        val finished = AtomicBoolean()
        fun finish(timeout: Boolean = false) {
            if (!finished.compareAndSet(false, true)) return
            if (timeout) ReminderCoordinator.backgroundFailure.set(true)
            pending.finish()
        }
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // Count IO queueing as well as time waiting for the shared alarm mutex.
                withTimeout(7_000L - (SystemClock.elapsedRealtime() - start)) {
                    if (LegacyNotificationCleanup.unlocked(application)) {
                        ReminderCoordinator.mutex.withLock { operation(application) }
                    }
                }
            } catch (_: TimeoutCancellationException) {
                ReminderCoordinator.backgroundFailure.set(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ReminderCoordinator.backgroundFailure.set(true)
                // Messages and intent extras can contain private ledger data. Log code locations only.
                val site = failure.stackTrace.firstOrNull { it.className.startsWith("com.aureus.moneytracking.") }
                Log.w("AureusReminders", "${receiver.javaClass.simpleName}: ${failure.javaClass.name} at $site")
            } finally {
                finish()
            }
        }
        // Coroutine cancellation cannot interrupt a blocked filesystem/Binder call. Finish independently
        // after 8 seconds, including IO dispatcher queueing, and cancel later side effects cooperatively.
        val deadline = deadlines.schedule({
            finish(timeout = true)
            task.cancel()
        }, 8_000L - (SystemClock.elapsedRealtime() - start), TimeUnit.MILLISECONDS)
        task.invokeOnCompletion { deadline.cancel(false); finish() }
        task.start()
    }
}
