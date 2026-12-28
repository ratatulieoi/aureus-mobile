package com.aureus.moneytracking.ui.settings

import com.aureus.moneytracking.contract.BACKUP_VERSION
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.storage.RestoreReview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSafetyTest {
    private val catalog = CategoryCatalog(listOf("Gaji"), listOf("Belanja harian"))
    private val data = LedgerSnapshot(emptyList(), emptyList(), catalog, NotificationPreferences(true))
    private val preview = BackupPreview(BACKUP_VERSION, data, emptyList())

    @Test fun replacingEvenAnEqualStateInvalidatesTheReviewAtEveryGate() {
        val ready = LedgerState.Ready(data, "generation")
        val recovery = LedgerState.Recovery("Tidak dapat dibaca")
        for ((original, replacement) in listOf(ready to ready.copy(), recovery to recovery.copy())) {
            val review = RestoreReview(preview, original, "revision")
            assertTrue(review.appliesTo(original))
            assertFalse(review.appliesTo(replacement))
            assertFalse(review.appliesTo(LedgerState.Loading))
        }
        assertFalse(RestoreReview(preview, ready, "revision").appliesTo(ready.copy(generation = "replacement")))
    }

    @Test fun categoryErrorsFollowTheSelectedTypeAndNormalizationBeforeSubmitting() {
        assertNotNull(categoryError(catalog, EXPENSE, "  ＢＥＬＡＮＪＡ\u00a0  Harian "))
        assertNull(categoryError(catalog, INCOME, "Belanja harian"))
        assertNotNull(categoryError(catalog, EXPENSE, " LANGGANAN "))
        assertNull(categoryError(catalog, INCOME, "Langganan"))
        assertNotNull(categoryError(catalog, INCOME, "\uFEFF   "))
        assertNotNull(categoryError(catalog, INCOME, "a".repeat(101)))
        assertNull(categoryError(catalog, EXPENSE, "a".repeat(100)))
    }
}
