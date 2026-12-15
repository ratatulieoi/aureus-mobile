package com.aureus.moneytracking.ui.updates

import com.aureus.moneytracking.update.UpdatePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class UpdatePresentationTest {
    @Test
    fun sizesUseIndonesianNumbersAndDecimalUnits() {
        assertEquals("Ukuran belum tersedia", updateSize(-1))
        assertEquals("0 B", updateSize(0))
        assertEquals("999 B", updateSize(999))
        assertEquals("1 KB", updateSize(1_000))
        assertEquals("1,5 MB", updateSize(1_500_000))
        assertEquals("1 GB", updateSize(1_000_000_000))
        assertEquals("256,5 MB", updateSize(256_500_000))
    }

    @Test
    fun downloadProgressIsIndeterminateWithoutAKnownSizeAndAlwaysBounded() {
        assertNull(updateProgress(10, 0))
        assertNull(updateProgress(10, -1))
        assertEquals(0f, updateProgress(-1, 100)!!, 0f)
        assertEquals(0.5f, updateProgress(50, 100)!!, 0f)
        assertEquals(1f, updateProgress(150, 100)!!, 0f)
        assertEquals(1f, updateProgress(Long.MAX_VALUE, 1)!!, 0f)
    }

    @Test
    fun phasesDescribePendingWorkInsteadOfClaimingInstallationSucceeded() {
        assertEquals("Menunggu izin pemasangan Android", updatePhaseLabel(UpdatePhase.SETTINGS))
        assertEquals("Menunggu konfirmasi pemasangan Android", updatePhaseLabel(UpdatePhase.INSTALLING))
        assertEquals("Pembaruan siap dipasang", updatePhaseLabel(UpdatePhase.READY))
        UpdatePhase.entries.forEach { phase ->
            val label = updatePhaseLabel(phase)
            assertFalse(label.isBlank())
            assertFalse(label.contains("berhasil", ignoreCase = true))
            assertFalse(label.contains("sudah terpasang", ignoreCase = true))
        }
    }
}
