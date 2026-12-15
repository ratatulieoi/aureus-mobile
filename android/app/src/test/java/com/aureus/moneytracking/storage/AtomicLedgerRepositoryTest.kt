package com.aureus.moneytracking.storage

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.migration.LegacyWebSnapshot
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicLedgerRepositoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val directory get() = File(temp.root, "aureus")
    private val ledger get() = File(directory, "ledger.json")
    private val archive get() = File(directory, "legacy-archive.json")
    private val day = LocalDate.of(2024, 1, 1)
    private val now = Instant.parse("2024-01-03T12:00:00Z")
    private val empty = LedgerSnapshot(emptyList(), emptyList(), Categories.defaults(), emptyList(), NotificationPreferences(false))
    private val preview = BackupCodec.decode(BackupCodec.encode(empty, now))

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private fun repository(
        capture: suspend () -> LegacyWebSnapshot = { error("unexpected WebView capture") },
        probe: suspend () -> Map<String, String> = { error("unexpected WebView probe") },
        rename: (File, File) -> Unit = ::move,
        sync: (File) -> Unit = {},
    ) = AtomicLedgerRepository(LedgerFiles(directory, rename, sync), capture, probe)

    private fun seed(values: Map<String, String>): LegacyWebSnapshot {
        directory.mkdirs()
        val payload = buildJsonObject {
            put("version", 1)
            put("origin", "https://localhost")
            put("capturedAtEpochMillis", 1)
            putJsonArray("values") {
                values.forEach { (key, value) -> addJsonArray { add(key); add(value) } }
            }
        }.toString()
        if (!archive.exists()) archive.writeText(buildJsonObject {
            put("archiveVersion", 1)
            put("payloadSha256", payload.toByteArray().sha256())
            put("payload", payload)
        }.toString())
        return LegacyWebSnapshot(values, archive)
    }

    private suspend fun fresh(): AtomicLedgerRepository = repository(capture = { seed(emptyMap()) }).also { it.initialize() }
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

    @Test fun failedRestoreBeforeRenameRetainsBothTheLedgerAndTheArchive() = runBlocking {
        val repo = fresh()
        committed(repo.setTheme(ThemeMode.DARK, repo.ready().generation))
        val before = ledger.readBytes()
        val archived = archive.readBytes()
        val failing = repository(rename = { from, to ->
            if (to == ledger) throw IOException("private content")
            move(from, to)
        })
        failing.initialize()
        val result = failing.restore(preview, failing.ready())
        rejected(result)
        assertFalse(result.toString().contains("private content"))
        assertArrayEquals(before, ledger.readBytes())
        assertArrayEquals(archived, archive.readBytes())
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

    @Test fun backgroundInitializationNeverWaitsForWebViewAndConfirmationRechecksLiveData() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val transactions = """[{"id":"x","type":"income","category":"Old","amount":"7","description":"Note","date":"2024-01-01"}]"""
        var values = mapOf("transactions" to transactions, "theme" to "dark")
        val repo = repository(capture = {
            started.complete(Unit)
            release.await()
            seed(values)
        })
        repo.initialize(false)
        assertTrue(repo.state.value is LedgerState.Recovery)
        assertFalse(directory.exists())
        val opening = async { repo.initialize() }
        try {
            withTimeout(5000) {
                started.await()
                repo.initialize(false)
            }
        } finally {
            release.complete(Unit)
        }
        opening.await()
        val review = repo.state.value as LedgerState.MigrationReview
        rejected(repo.acceptMigration(review.copy()))
        values = mapOf("transactions" to "[]")
        rejected(repo.acceptMigration(review))
        assertFalse(ledger.exists())
        assertTrue(repo.state.value is LedgerState.Recovery)
        values = mapOf("transactions" to transactions, "theme" to "dark")
        repo.initialize()
        val newReview = repo.state.value as LedgerState.MigrationReview
        rejected(repo.acceptMigration(review))
        committed(repo.acceptMigration(newReview))
        assertEquals(ThemeMode.DARK, repo.ready().snapshot.theme)
        assertEquals("Old", repo.ready().snapshot.transactions.single().category)
        assertEquals(7L, repo.ready().snapshot.transactions.single().amount)
        assertEquals(archive.readText(), repo.readLegacyArchive())
    }

    @Test fun conflictingWebHistoryDoesNotOverwriteThePrototype() = runBlocking {
        val old = mapOf("transactions" to "[]", "theme" to "dark")
        seed(old)
        val digest = Json.parseToJsonElement(archive.readText()).jsonObject.getValue("payloadSha256").jsonPrimitive.content
        val native = """{"nativeSchemaVersion":1,"ledger":{"version":6,"transactions":[{"id":"kept","type":"expense","amount":33,"category":"Old","description":"Record","date":"2024-01-01T00:00:00.000Z"}],"categories":{"income":[],"expense":[]},"subscriptions":[],"notifications":[],"notificationPreferences":{"enabled":true}},"migration":{"complete":true,"sourceKey":"legacy-arrays","archiveSha256":"$digest"}}"""
        ledger.writeText(native)
        var live = old + ("aureusLedgerV6" to "{}")
        val repo = repository(probe = { live })
        repo.initialize(false)
        assertTrue(repo.state.value is LedgerState.Recovery)
        repo.initialize()
        assertTrue(repo.state.value is LedgerState.Recovery)
        assertEquals(native, ledger.readText())
        live = old
        repo.initialize()
        val snapshot = repo.ready().snapshot
        assertEquals("kept", snapshot.transactions.single().id)
        assertEquals(DEFAULT_ACCOUNT_ID, snapshot.transactions.single().accountId)
        assertTrue(snapshot.notificationPreferences.enabled)
        assertEquals(ThemeMode.DARK, snapshot.theme)
        val after = repository()
        after.initialize(false)
        assertEquals(repo.ready(), after.ready())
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

    @Test fun archiveOrLedgerCorruptionNeverFallsBackToFreshData() = runBlocking {
        val repo = fresh()
        val valid = ledger.readText()
        val raw = archive.readText()
        ledger.writeText(valid.replace("Tunai", "Other"))
        val badLedger = repository()
        badLedger.initialize()
        assertTrue(badLedger.state.value is LedgerState.Recovery)
        ledger.writeText(valid)
        archive.writeText(raw.replace("localhost", "otherhost"))
        val badArchive = repository()
        badArchive.initialize()
        assertTrue(badArchive.state.value is LedgerState.Recovery)
        rejected(repo.setTheme(ThemeMode.DARK, repo.ready().generation))
        assertEquals(valid, ledger.readText())
        val oldArchive = archive.readBytes()
        committed(badArchive.restore(preview, badArchive.state.value))
        assertArrayEquals(oldArchive, archive.readBytes())
        val after = repository()
        after.initialize()
        assertEquals(badArchive.ready(), after.ready())
    }

    @Test fun interruptedArchiveAllowsOnlyReviewedReplacementAndSurvivesReopen() = runBlocking {
        directory.mkdirs()
        val pending = File(directory, "legacy-archive.json.new").apply { writeBytes(byteArrayOf(-1, 0, 3)) }
        var captures = 0
        val repo = repository(capture = { captures++; seed(emptyMap()) })
        repo.initialize()
        val review = repo.state.value as LedgerState.Recovery
        assertEquals(0, captures)
        rejected(repo.restore(preview, review.copy()))
        pending.writeBytes(byteArrayOf(-1, 0, 4))
        rejected(repo.restore(preview, review))
        assertFalse(ledger.exists())
        repo.initialize()
        committed(repo.restore(preview, repo.state.value))
        val reopened = repository()
        reopened.initialize()
        assertEquals(repo.ready(), reopened.ready())
        committed(reopened.restore(preview, reopened.ready()))
        assertFalse(archive.exists())
        assertArrayEquals(byteArrayOf(-1, 0, 4), pending.readBytes())
    }

    @Test fun competingArchiveGenerationsRemainUntouchedAndBothGuardRestore() = runBlocking {
        seed(emptyMap())
        val backup = File(directory, "legacy-archive.json.bak").apply { writeText("older") }
        val repo = repository()
        for (file in listOf(backup, archive)) {
            repo.initialize()
            val review = repo.state.value as LedgerState.Recovery
            file.appendText(" ")
            rejected(repo.restore(preview, review))
            assertFalse(ledger.exists())
        }
        val raw = archive.readBytes()
        val older = backup.readBytes()
        repo.initialize()
        committed(repo.restore(preview, repo.state.value))
        val reopened = repository()
        reopened.initialize(false)
        assertEquals(repo.ready(), reopened.ready())
        assertArrayEquals(raw, archive.readBytes())
        assertArrayEquals(older, backup.readBytes())
    }

    @Test fun missingNativeFileAndAmbiguousPrototypeWritesCannotRestartAsEmpty() = runBlocking {
        val before = fresh().ready()
        val old = ledger.readBytes()
        assertTrue(ledger.delete())
        var captures = 0
        val repo = repository(capture = { captures++; seed(emptyMap()) })
        repo.initialize()
        assertTrue(repo.state.value is LedgerState.Recovery)
        assertEquals(0, captures)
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
