package com.aureus.moneytracking.platform

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aureus.moneytracking.contract.BackupValidationException
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.LedgerQueries
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupFilesInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = BackupFiles(context)
    private val authority = "${context.packageName}.fileprovider"
    private val created = mutableListOf<Uri>()
    private val snapshot = LedgerSnapshot(
        emptyList(), emptyList(), CategoryCatalog(emptyList(), emptyList()), emptyList(), NotificationPreferences(false),
    )
    private val month = YearMonth.of(2026, 3)
    private val zone = ZoneId.of("Asia/Jakarta")
    private val raw = "{\"archiveVersion\":1,\"payload\":\"é\"}\n"

    @After fun cleanUp() {
        created.forEach { context.contentResolver.delete(it, null, null) }
    }

    @Test fun pickerIsReadOnlyAndFileUrisAreRejectedBeforeAccess() {
        val picker = files.importIntent()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
        assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE))
        assertTrue("application/json" in requireNotNull(picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)))
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, picker.flags)
        val uri = Uri.fromFile(File(context.cacheDir, "outside.json"))
        assertThrows(BackupValidationException::class.java) { runBlocking { files.read(uri) } }
        assertThrows(BackupValidationException::class.java) { runBlocking { files.saveArchive(uri, raw) } }
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(context, authority, File(context.cacheDir, "outside.json"))
        }
    }

    @Test fun sharesUniqueFilesWithOnlyTemporaryReadAccessAndNoInlineFinancialText() = runBlocking {
        val archive = sharedUri(files.shareArchive(raw), "application/json")
        val backup = sharedUri(files.shareBackup(snapshot), "application/json")
        val csv = sharedUri(files.shareCsv(snapshot, month, zone), "text/csv")
        assertNotEquals(archive, sharedUri(files.shareArchive(raw), "application/json"))
        assertEquals(raw, files.read(archive))
        assertEquals(snapshot, BackupCodec.decode(files.read(backup)).snapshot)
        assertArrayEquals(LedgerQueries.monthlyCsv(snapshot, month, zone).encodeToByteArray(), readBytes(csv))
    }

    @Test fun saveTruncatesTheSelectedDocumentAndPreservesExactUtf8() = runBlocking {
        val uri = sharedUri(files.shareBackup(snapshot), "application/json")
        files.saveArchive(uri, raw)
        assertArrayEquals(raw.encodeToByteArray(), readBytes(uri))
        files.saveCsv(uri, snapshot, month, zone)
        assertArrayEquals(LedgerQueries.monthlyCsv(snapshot, month, zone).encodeToByteArray(), readBytes(uri))
        files.saveBackup(uri, snapshot)
        assertEquals(snapshot, BackupCodec.decode(files.read(uri)).snapshot)
    }

    private fun readBytes(uri: Uri) = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }

    private fun sharedUri(chooser: Intent, mime: String): Uri {
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(mime, send.type)
        val uri = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        created += uri
        assertEquals("content", uri.scheme)
        assertEquals(authority, uri.authority)
        assertEquals("aureus_exports", uri.pathSegments.first())
        assertEquals(2, uri.pathSegments.size)
        for (intent in listOf(chooser, send)) {
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals(uri, checkNotNull(intent.clipData).getItemAt(0).uri)
            assertTrue(!intent.hasExtra(Intent.EXTRA_TEXT))
        }
        return uri
    }
}
