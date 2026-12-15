package com.aureus.moneytracking.storage

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.emptyLedger
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicLedgerRepositoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val directory get() = File(temp.root, "aureus")
    private val ledger get() = File(directory, "ledger.json")
    private val day = LocalDate.of(2024, 1, 1)
    private val now = Instant.parse("2024-01-03T12:00:00Z")
    private val empty = emptyLedger()
    private val preview = BackupCodec.decode(BackupCodec.encode(empty, now))

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private fun repository(
        rename: (File, File) -> Unit = ::move,
        sync: (File) -> Unit = {},
    ) = AtomicLedgerRepository(LedgerFiles(directory, rename, sync))

    private suspend fun fresh(): AtomicLedgerRepository = repository().also { it.initialize() }
    private fun LedgerRepository.ready() = state.value as LedgerState.Ready
    private fun committed(result: WriteResult) = assertTrue("Expected a verified commit", result is WriteResult.Committed)
    private fun rejected(result: WriteResult) = assertTrue("Expected a rejected write", result is WriteResult.Rejected)

    @Test fun generationSurvivesEditsAndRestartButIdenticalRestoreInvalidatesOldActions() = runBlocking {
        val repo = fresh()
        val first = repo.ready()
        committed(repo.setTheme(ThemeMode.DARK, first.generation))
        rejected(repo.restore(preview, first))
        rejected(repo.restore(preview, repo.ready().copy()))
        val reopened = repository()
        reopened.initialize(false)
        assertEquals(first.generation, reopened.ready().generation)
        assertEquals(ThemeMode.DARK, reopened.ready().snapshot.theme)
        val prior = reopened.ready()
        val same = BackupCodec.decode(BackupCodec.encode(prior.snapshot, now))
        committed(reopened.restore(same, prior))
        assertNotEquals(prior.generation, reopened.ready().generation)
        assertEquals(prior.snapshot, reopened.ready().snapshot)
        rejected(reopened.setNotificationsEnabled(true, prior.generation))
        rejected(reopened.restore(same, prior))
        rejected(repo.setTheme(ThemeMode.LIGHT, first.generation))
        assertTrue(repo.state.value is LedgerState.Recovery)
        val latest = repository()
        latest.initialize()
        assertEquals(reopened.ready(), latest.ready())
    }

    @Test fun failedRestoreBeforeRenameRetainsTheLedger() = runBlocking {
        val repo = fresh()
        committed(repo.setTheme(ThemeMode.DARK, repo.ready().generation))
        val before = ledger.readBytes()
        val failing = repository(rename = { from, to ->
            if (to == ledger) throw IOException("private content")
            move(from, to)
        })
        failing.initialize()
        val result = failing.restore(preview, failing.ready())
        rejected(result)
        assertFalse(result.toString().contains("private content"))
        assertArrayEquals(before, ledger.readBytes())
        failing.initialize()
        assertEquals(repo.ready(), failing.ready())
    }

    @Test fun failedDirectorySyncDoesNotPublishAnUnverifiedCommitOrRepeatThePayment() = runBlocking {
        val before = fresh().ready()
        val failing = repository(sync = { throw IOException("private content") })
        failing.initialize()
        rejected(failing.addSubscription(SubscriptionDraft("Air", 12000, day, 1), before.generation))
        assertTrue(failing.state.value is LedgerState.Recovery)
        rejected(failing.addSubscription(SubscriptionDraft("Air", 12000, day, 1), before.generation))
        val reopened = repository()
        reopened.initialize()
        assertEquals(1, reopened.ready().snapshot.subscriptions.size)
        assertEquals(12000L, reopened.ready().snapshot.transactions.single().amount)
        repeat(2) { committed(reopened.reconcile(now, ZoneOffset.UTC)) }
        assertEquals(3, reopened.ready().snapshot.transactions.size)
        assertEquals(day.plusDays(3), reopened.ready().snapshot.subscriptions.single().nextPaymentDate)
    }

    @Test fun backgroundInitializationNeverCreatesDataOrWaitsForAnOpeningLedger() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val repo = repository(rename = { from, to ->
            started.countDown()
            check(release.await(10, TimeUnit.SECONDS))
            move(from, to)
        })
        repo.initialize(false)
        assertTrue(repo.state.value is LedgerState.Recovery)
        assertFalse(directory.exists())
        val opening = async(Dispatchers.IO) { repo.initialize() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            withTimeout(5000) { repo.initialize(false) }
            assertFalse(ledger.exists())
        } finally {
            release.countDown()
        }
        opening.await()
        assertEquals(empty, repo.ready().snapshot)
        assertEquals("Tunai", repo.ready().snapshot.accounts.single().name)
    }

    @Test fun unknownNativeVersionRequiresExactRecoveryAndKeepsItsOriginalBytes() = runBlocking {
        directory.mkdirs()
        val unsupported = """{"nativeSchemaVersion":99,"private content":"secret note"}"""
        ledger.writeText(unsupported)
        val repo = repository()
        repo.initialize()
        val recovery = repo.state.value as LedgerState.Recovery
        assertFalse(recovery.toString().contains("private content"))
        assertEquals(unsupported, ledger.readText())
        rejected(repo.restore(preview, recovery.copy()))
        ledger.writeText("later changes")
        rejected(repo.restore(preview, recovery))
        assertEquals("later changes", ledger.readText())
        repo.initialize()
        val bad = preview.copy(snapshot = empty.copy(monthStartDay = 32))
        rejected(repo.restore(bad, repo.state.value))
        assertEquals("later changes", ledger.readText())
        committed(repo.restore(preview, repo.state.value))
        assertEquals("later changes", directory.listFiles()!!.single { it.name.startsWith("recovery-") }.readText())
        assertEquals(empty, repo.ready().snapshot)
    }

    @Test fun ledgerCorruptionNeverFallsBackToFreshData() = runBlocking {
        val repo = fresh()
        val corrupt = ledger.readText().replace("Tunai", "Other")
        ledger.writeText(corrupt)
        val badLedger = repository()
        badLedger.initialize()
        assertTrue(badLedger.state.value is LedgerState.Recovery)
        rejected(repo.setTheme(ThemeMode.DARK, repo.ready().generation))
        assertEquals(corrupt, ledger.readText())
        committed(badLedger.restore(preview, badLedger.state.value))
        val after = repository()
        after.initialize()
        assertEquals(badLedger.ready(), after.ready())
    }

    @Test fun missingNativeFileAndAmbiguousWritesCannotRestartAsEmpty() = runBlocking {
        val before = fresh().ready()
        val old = ledger.readBytes()
        assertTrue(ledger.delete())
        val repo = repository()
        repo.initialize()
        assertTrue(repo.state.value is LedgerState.Recovery)
        ledger.writeBytes(old)
        val backup = File(directory, "ledger.json.bak").apply { writeText("other") }
        repo.initialize()
        assertTrue(repo.state.value is LedgerState.Recovery)
        assertArrayEquals(old, ledger.readBytes())
        assertEquals("other", backup.readText())
        assertTrue(backup.delete())
        assertTrue(ledger.renameTo(backup))
        repo.initialize()
        assertEquals(before, repo.ready())
        assertTrue(ledger.isFile)
    }

    @Test fun unresolvedRestoreAfterRenameKeepsTheLastVerifiedLedgerPrivate() = runBlocking {
        val repo = fresh()
        committed(repo.setTheme(ThemeMode.DARK, repo.ready().generation))
        val old = ledger.readBytes()
        val failing = repository(rename = { from, to ->
            move(from, to)
            if (to == ledger) throw IOException()
        })
        failing.initialize()
        rejected(failing.restore(preview, failing.ready()))
        assertTrue(failing.state.value is LedgerState.Recovery)
        val retained = directory.listFiles()!!.single { it.name.startsWith("recovery-") }
        assertArrayEquals(old, retained.readBytes())
        assertEquals(listOf("aureus"), temp.root.list()!!.toList())
        val after = repository()
        after.initialize()
        assertEquals(empty, after.ready().snapshot)
        assertNotEquals(repo.ready().generation, after.ready().generation)
    }

    @Test fun concurrentEditsAndReconciliationUseOneCommittedSnapshot() = runBlocking {
        val repo = fresh()
        val generation = repo.ready().generation
        committed(repo.addSubscription(SubscriptionDraft("Air", 5000, day, 1, createTransactionNow = false), generation))
        val changes = List(6) { index -> async { repo.addAccount("Bank $index", index.toLong(), generation) } }
        val renewals = async { repo.reconcile(now, ZoneOffset.UTC) }
        changes.awaitAll().forEach(::committed)
        committed(renewals.await())
        val account = repo.ready().snapshot.accounts.last().id
        val draft = TransactionDraft(TransactionType.TRANSFER, 90, TRANSFER_CATEGORY, "Cash", day, toAccountId = account, fee = 3)
        committed(repo.addTransaction(draft, generation))
        val row = repo.ready().snapshot.transactions.first()
        committed(repo.pinTransaction(row.id, generation))
        committed(repo.deleteTransaction(row.id, generation))
        rejected(repo.deleteAccount(account, generation))
        committed(repo.setBudget(CategoryBudget("Langganan", 6000), generation))
        committed(repo.setMonthStartDay(31, generation))
        committed(repo.setNotificationsEnabled(true, generation))
        val updated = repo.ready()
        assertEquals(7, updated.snapshot.accounts.size)
        assertEquals(2, updated.snapshot.transactions.size)
        assertEquals(draft, updated.snapshot.templates.single().draft(day))
        val backup = BackupCodec.decode(BackupCodec.encode(updated.snapshot, now))
        committed(repo.restore(backup, updated))
        val after = repository()
        after.initialize()
        assertEquals(updated.snapshot.copy(notificationPreferences = NotificationPreferences(false)), after.ready().snapshot)
    }
}
