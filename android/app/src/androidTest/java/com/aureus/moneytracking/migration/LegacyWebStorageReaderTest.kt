package com.aureus.moneytracking.migration

import android.util.AtomicFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LegacyWebStorageReaderTest {
    private val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, UUID.randomUUID().toString())
        .apply { check(mkdir()) }
    private val archive = AtomicFile(File(directory, "legacy-archive.json"))
    private val captured = """{"version":1,"origin":"https://localhost","capturedAtEpochMillis":1,"values":[["aureusLedgerV6","{broken"],["", ""],["\ud800", "\udc00\u0000"],["__proto__","\ud83d\udcb0"]]}"""

    @After fun cleanUp() {
        directory.deleteRecursively()
    }

    private fun read(fresh: Boolean = false, capture: suspend () -> String) = runBlocking {
        readOrCaptureLegacyArchive(archive, fresh, capture)
    }

    @Test fun updatedBeforeFirstUseAndRetryNeedNoWebViewWithoutAProfile() {
        val first = read(fresh = true) { error("Unexpected WebView") }
        assertTrue(first.values.isEmpty())
        val original = first.archiveFile.readBytes()
        assertEquals(first, read(fresh = true) { error("Unexpected WebView") })
        assertArrayEquals(original, first.archiveFile.readBytes())
    }

    @Test fun verifiedEmptyStoreIsDifferentFromAFailedProbe() {
        assertThrows(IOException::class.java) { read { throw IOException("No WebView") } }
        assertFalse(archive.baseFile.exists())
        val empty = captured.substringBefore("[[") + "[]}"
        assertTrue(read { empty }.values.isEmpty())
    }

    @Test fun preferenceOnlyStoreIsPreservedAndCannotReplaceAnExistingLedger() {
        val preferences = captured.substringBefore("[[") + """[["theme","dark"]]}"""
        val pending = File(directory, "ledger.json.pending").apply { writeText("partial") }
        assertThrows(IOException::class.java) { read { preferences } }
        assertThrows(IOException::class.java) { read(fresh = true) { error("Unexpected WebView") } }
        assertFalse(archive.baseFile.exists())
        check(pending.delete())
        assertEquals(mapOf("theme" to "dark"), read { preferences }.values)
        assertThrows(IOException::class.java) { read(fresh = true) { captured } }
    }

    @Test fun capturesInvalidLedgerAndAllRawCodeUnitsWithoutReencodingOnRetry() {
        val snapshot = read { captured }
        assertEquals(mapOf("aureusLedgerV6" to "{broken", "" to "", "\ud800" to "\udc00\u0000", "__proto__" to "💰"), snapshot.values)
        assertFalse(snapshot.toString().contains("broken"))
        val original = snapshot.archiveFile.readBytes()
        val envelope = JSONObject(original.toString(Charsets.US_ASCII))
        assertEquals(captured, envelope.getString("payload"))
        val digest = MessageDigest.getInstance("SHA-256").digest(captured.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(digest, envelope.getString("payloadSha256"))
        assertEquals(snapshot, read { captured.replace("Millis\":1", "Millis\":2") })
        assertArrayEquals(original, snapshot.archiveFile.readBytes())
    }

    @Test fun oldArchiveNeverWinsOverChangedOrUnreadableWebStorage() {
        val file = read { captured }.archiveFile
        val original = file.readBytes()
        assertThrows(IOException::class.java) { read { captured.replace("broken", "changed") } }
        assertThrows(IOException::class.java) { read(fresh = true) { captured.substringBefore("[[") + "[]}" } }
        assertThrows(IOException::class.java) { read { throw IOException("No WebView") } }
        assertThrows(CancellationException::class.java) { read { throw CancellationException() } }
        assertArrayEquals(original, file.readBytes())
    }

    @Test fun incompleteBadDigestAndDuplicateEnvelopeFieldsBlockRecapture() {
        val file = read { captured }.archiveFile
        val original = file.readText()
        for (invalid in listOf(original.dropLast(1), original.replace("broken", "changed"), "{\"archiveVersion\":1," + original.drop(1))) {
            file.writeText(invalid)
            assertThrows(IOException::class.java) { read { error("Unexpected recapture") } }
            assertEquals(invalid, file.readText())
        }
    }

    @Test fun interruptedFirstWriteAndInvalidCapturesNeverCreateAReplacement() {
        val staging = File(directory, "legacy-archive.json.new").apply { writeText("partial") }
        assertThrows(IOException::class.java) { read { error("Unexpected recapture") } }
        assertEquals("partial", staging.readText())
        check(staging.delete())
        for (invalid in listOf(
            captured.replace("https://", "http://"),
            captured.replace("__proto__", "aureusLedgerV6"),
            captured.replace("\"{broken\"", "null"),
            captured + "{}",
        )) {
            assertThrows(IOException::class.java) { read { invalid } }
        }
        assertThrows(CancellationException::class.java) { read { throw CancellationException() } }
        assertFalse(archive.baseFile.exists())
    }
}
