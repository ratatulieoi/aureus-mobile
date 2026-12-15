package com.aureus.moneytracking.ui

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.storage.AtomicLedgerRepository
import com.aureus.moneytracking.storage.LedgerFiles
import com.aureus.moneytracking.storage.MigrationMetadata
import com.aureus.moneytracking.storage.NativeLedger
import com.aureus.moneytracking.storage.NativeLedgerCodec
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LedgerSessionTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = Instant.parse("2026-04-03T12:00:00Z")
    private val empty = LedgerSnapshot(emptyList(), emptyList(), Categories.defaults(), emptyList(), NotificationPreferences(false))
    private val synced = mutableListOf<LedgerSnapshot>()
    private var failSync = false
    private val scheduler = object : ReminderScheduler {
        override suspend fun sync(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId) {
            synced.add(snapshot)
            if (failSync) throw IOException("private detail")
        }
    }

    private fun session(data: String): LedgerSession {
        val dir = folder.newFolder()
        File(dir, "ledger.json").writeText(data)
        val files = LedgerFiles(dir, { from, to -> Files.move(from.toPath(), to.toPath(), REPLACE_EXISTING) }, {})
        val repository = AtomicLedgerRepository(files, { error("unexpected migration") }, { error("unexpected probe") })
        return LedgerSession(repository, scheduler) { LocalClock(now, ZoneOffset.UTC) }
    }

    @Test fun recoverySurvivesPickerResumeAndOnlyAConfirmedRestoreSchedules() = runBlocking {
        val session = session("corrupt")
        val gate = session.refresh().ledger as LedgerState.Recovery
        assertSame(gate, session.refresh().ledger)
        val backup = BackupPreview(BACKUP_VERSION, empty.copy(notificationPreferences = NotificationPreferences(true)), emptyList())
        val rejected = session.change(null) { restore(backup, gate.copy()) }
        assertTrue(rejected.second is WriteResult.Rejected)
        assertTrue(synced.isEmpty())
        val restored = session.change(null) { restore(backup, gate) }
        assertTrue(restored.second is WriteResult.Committed)
        assertEquals(empty, synced.single())
        assertSame((restored.first.ledger as LedgerState.Ready).snapshot, synced.single())
    }

    @Test fun editsReconcileBeforeSchedulingAndFailuresDoNotRepeatPayments() = runBlocking {
        val ledger = NativeLedger(empty, MigrationMetadata("backup:$BACKUP_VERSION", null))
        val session = session(NativeLedgerCodec.encode(ledger))
        val original = session.refresh().ledger as LedgerState.Ready
        assertEquals(empty, synced.single())
        failSync = true
        val (frame, result) = session.change(original.generation) {
            addSubscription(SubscriptionDraft("Air", 1000, LocalDate.of(2026, 4, 1), 1), original.generation)
        }
        assertTrue(result is WriteResult.Committed)
        assertFalse(checkNotNull(frame.warning).contains("private detail"))
        assertEquals(3, synced.last().transactions.size)
        assertSame((frame.ledger as LedgerState.Ready).snapshot, synced.last())
        failSync = false
        val retried = session.refresh(retry = true)
        assertNull(retried.warning)
        assertEquals(3, synced.last().transactions.size)
        val preview = BackupPreview(BACKUP_VERSION, empty, emptyList())
        val replaced = session.change(null) { restore(preview, retried.ledger) }
        assertTrue(replaced.second is WriteResult.Committed)
        assertEquals(empty, synced.last())
        val count = synced.size
        val stale = session.change(original.generation) { error("must not submit an obsolete draft") }
        assertTrue(stale.second is WriteResult.Rejected)
        assertEquals(count, synced.size)
    }
}
