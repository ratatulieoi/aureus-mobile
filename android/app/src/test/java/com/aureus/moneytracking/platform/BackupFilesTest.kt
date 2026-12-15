package com.aureus.moneytracking.platform

import com.aureus.moneytracking.contract.BackupValidationException
import com.aureus.moneytracking.domain.BackupCodec
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFilesTest {
    @Test fun readsStrictUtf8AcrossChunksAndRemovesOnlyTheOptionalLeadingBom() {
        val text = " \r\n{\"description\":\"${"a".repeat(8170)}💸\uFEFFé\"}\n"
        assertEquals(text, readBackupText(text.byteInputStream()))
        assertEquals(text, readBackupText("\uFEFF$text".byteInputStream()))
    }

    @Test fun refusesMalformedOverlongAndTruncatedSequencesInsteadOfReplacingThem() {
        for (invalid in listOf(
            byteArrayOf(0xff.toByte()),
            byteArrayOf(0xc0.toByte(), 0xaf.toByte()),
            byteArrayOf(0xe2.toByte(), 0x82.toByte()),
        )) {
            val error = assertThrows(BackupValidationException::class.java) {
                readBackupText(("{}".encodeToByteArray() + invalid).inputStream())
            }
            assertTrue(error.message.orEmpty().contains("UTF-8"))
        }
    }

    @Test fun rejectsAccidentalFilesAndLeavesObjectValidationToTheCodec() {
        for (invalid in listOf("", "\uFEFF \n", "[]", "\uFEFFTanggal,Jenis\r\n", "%PDF-1.7")) {
            assertThrows(BackupValidationException::class.java) { readBackupText(invalid.byteInputStream()) }
        }
        val archive = """{"archiveVersion":1,"payload":"raw"}"""
        val text = readBackupText(archive.byteInputStream())
        assertEquals(archive, text)
        assertThrows(BackupValidationException::class.java) { BackupCodec.decode(text) }
    }

    @Test fun acceptsTheByteLimitAndConsumesOnlyOneExcessByteFromALargerStream() {
        val limit = 16 * 1024 * 1024
        val bytes = ByteArray(limit + 20) { ' '.code.toByte() }
        "{\"é\":1}".encodeToByteArray().copyInto(bytes)
        val exact = readBackupText(ByteArrayInputStream(bytes, 0, limit))
        assertEquals(limit - 1, exact.length)
        val tooLong = bytes.inputStream()
        val error = assertThrows(BackupValidationException::class.java) { readBackupText(tooLong) }
        assertTrue(error.message.orEmpty().contains("16 MiB"))
        assertEquals(19, tooLong.available())
    }

    @Test fun propagatesProviderFailuresInsteadOfReturningAPartialObject() {
        val source = object : InputStream() {
            override fun read(): Int = throw IOException("offline")
        }
        assertThrows(IOException::class.java) { readBackupText(source) }
    }
}
