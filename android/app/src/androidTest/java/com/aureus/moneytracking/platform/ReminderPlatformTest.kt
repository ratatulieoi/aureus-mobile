package com.aureus.moneytracking.platform

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aureus.moneytracking.contract.BACKUP_VERSION
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.NotificationDraft
import com.aureus.moneytracking.contract.SubscriptionDraft
import com.aureus.moneytracking.contract.WriteResult
import com.aureus.moneytracking.domain.NotificationPlanner
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** CI starts this case on a clean install with POST_NOTIFICATIONS granted. No Activity starts the ledger. */
@RunWith(AndroidJUnit4::class)
class ReminderPlatformTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = LedgerRepositoryFactory.create(context)
    private val scheduler = AndroidReminderScheduler(context)
    private val store = ReminderStateFile(context)
    private val notifications = requireNotNull(context.getSystemService(NotificationManager::class.java))
    private val zone = ZoneId.systemDefault()
    private val ready get() = repository.state.value as LedgerState.Ready

    @Test fun bootDeliveryTakeoverAndDisabledRestore() = runBlocking {
        assertTrue(AndroidReminderScheduler.canNotify(context))
        ReminderCoordinator.mutex.withLock {
            assertNull(ReminderCoordinator.readyLedger(context))
        }
        val now = Instant.now().truncatedTo(ChronoUnit.MINUTES)
        // Reconciliation and the test alarm must be on the same local day, including near midnight.
        val future = now.plusSeconds(7_200).atZone(zone).withMinute(15).toInstant()
        val past = now.minusSeconds(7_200)

        repository.initialize()
        val generation = ready.generation
        val due = future.atZone(zone)
        committed(repository.addSubscription(SubscriptionDraft("Musik", 59_000, due.toLocalDate().minusDays(30), 30,
            createTransactionNow = false), generation))
        val sub = ready.snapshot.subscriptions.single()
        committed(repository.addNotification(NotificationDraft("Bayar {name}", "Rp {amount}, {due}", 0,
            due.toLocalTime().toString(), listOf(sub.id)), generation))
        committed(repository.setNotificationsEnabled(true, generation))
        val candidate = NotificationPlanner.plan(ready.snapshot, now, zone).first()
        assertEquals(future, candidate.at)
        scheduler.sync(ready.snapshot, now, zone)

        // The foreground has already charged this cycle. The native queue retains today's time.
        val checkpoint = future.minusSeconds(1)
        committed(repository.reconcile(checkpoint, zone))
        assertTrue(NotificationPlanner.plan(ready.snapshot, checkpoint, zone).none { it.at == future })
        scheduler.sync(ready.snapshot, checkpoint, zone)
        val queued = store.read()
        assertEquals(generation, queued.generation)
        assertEquals(candidate, queued.pending.first().reminder)
        assertEquals(64, queued.pending.size)
        assertEquals(64, queued.pending.map { it.reminder.id }.distinct().size)
        val carried = queued.pending.first()
        assertNotNull(nativeIntent(carried))
        // Simulate lost registrations on reboot. Recovery must use the journal, not just the advanced checkpoint.
        checkNotNull(nativeIntent(carried)).cancel()
        ReminderCoordinator.mutex.withLock {
            assertNotNull(ReminderCoordinator.readyLedger(context))
            ReminderCoordinator.syncLocked(context, Instant.now(), zone)
        }
        assertNotNull(nativeIntent(carried))
        assertEquals(1, store.read().pending.count { it.key == carried.key })

        // Give Android a due alarm, then replay its original broadcast after the user dismisses it.
        val delayed = past.atZone(zone)
        committed(repository.addSubscription(SubscriptionDraft("Tertunda", 20_000, delayed.toLocalDate(), 30,
            createTransactionNow = false), generation))
        val second = ready.snapshot.subscriptions.last()
        committed(repository.addNotification(NotificationDraft("Jatuh tempo", "{name}", 30,
            delayed.toLocalTime().toString(), listOf(second.id)), generation))
        val earlier = past.minusSeconds(1)
        val plan = NotificationPlanner.plan(ready.snapshot, earlier, zone).single { it.at == past }
        val entry = PendingReminder(plan, checkNotNull(ReminderCoordinator.signature(ready.snapshot, plan.notificationId, second.id, zone)))
        val key = entry.key
        scheduler.sync(ready.snapshot, earlier, zone)
        // Do not rely on the emulator's inexact delivery interval. Use the registered PendingIntent if still pending.
        ReminderCoordinator.mutex.withLock {
            if (key !in store.read().delivered) checkNotNull(nativeIntent(entry)).send()
        }
        await { key in store.read().delivered && notifications.activeNotifications.any { it.tag == key } }
        val posted = notifications.activeNotifications.single { it.tag == key }
        if (Build.VERSION.SDK_INT >= 26) assertEquals("aureus-reminders", posted.notification.channelId)
        notifications.cancel(key, posted.id)
        await { notifications.activeNotifications.none { it.tag == key } }
        ReminderCoordinator.mutex.withLock { ReminderCoordinator.deliverLocked(context, key, entry.token(generation)) }
        assertTrue(notifications.activeNotifications.none { it.tag == key })

        val before = ready
        committed(repository.restore(BackupPreview(BACKUP_VERSION, before.snapshot, emptyList()), before))
        assertFalse(ready.snapshot.notificationPreferences.enabled)
        assertTrue(ready.generation != before.generation)
        scheduler.sync(before.snapshot, now, zone)
        ReminderCoordinator.mutex.withLock {
            ReminderCoordinator.deliverLocked(context, carried.key, carried.token(generation))
        }
        assertEquals(ready.generation, store.read().generation)
        assertTrue(store.read().pending.isEmpty())
        assertNull(nativeIntent(carried))
        assertTrue(notifications.activeNotifications.none { it.tag == key || it.id == candidate.id })
    }

    private fun committed(result: WriteResult) = assertTrue(result.toString(), result is WriteResult.Committed)

    private suspend fun await(condition: () -> Boolean) = withTimeout(15_000) {
        while (!ReminderCoordinator.mutex.withLock { condition() }) delay(50)
    }

    private fun nativeIntent(entry: PendingReminder): PendingIntent? = PendingIntent.getBroadcast(context, entry.reminder.id,
        Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderCoordinator.ACTION
            data = Uri.Builder().scheme("aureus").authority("reminder").appendPath(entry.key).build()
        }, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
}
