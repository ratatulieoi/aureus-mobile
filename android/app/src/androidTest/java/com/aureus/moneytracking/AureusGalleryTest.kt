package com.aureus.moneytracking

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.emptyLedger
import com.aureus.moneytracking.ui.design.monthLabel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** CI clears the disposable profile before EACH method. No core-flow or upgrade fixture dependency. */
@RunWith(AndroidJUnit4::class)
class AureusGalleryTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val evidence get() = File(checkNotNull(app.getExternalFilesDir(null)), "evidence")
    private val today = LocalDate.now(ZoneId.systemDefault())
    private var activity: MainActivity? = null

    private fun gallery(empty: Boolean = false, block: () -> Unit) {
        // Use the same repository/validated restore as the platform tests, before starting the UI.
        runBlocking {
            val repository = LedgerRepositoryFactory.create(app)
            repository.initialize()
            val ready = repository.state.value as LedgerState.Ready
            assertTrue("Gallery requires a cleared profile", ready.snapshot.transactions.isEmpty())
            val snapshot = if (empty) ready.snapshot else fixture()
            assertTrue(repository.restore(BackupPreview(BACKUP_VERSION, snapshot, emptyList()), ready) is WriteResult.Committed)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity = it }
            ui.waitUntil(TIMEOUT) {
                ui.onAllNodes(hasText("Hanya di perangkat ini") or hasText("Beranda")).fetchSemanticsNodes().isNotEmpty()
            }
            if (ui.onAllNodesWithText("Hanya di perangkat ini").fetchSemanticsNodes().isNotEmpty()) {
                scroll(hasText("Hanya di perangkat ini")).performClick()
            }
            visible(hasText("Beranda") and isSelected())
            block()
        }
    }

    private fun fixture(): LedgerSnapshot {
        val at = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant()
        return LedgerSnapshot(
            transactions = listOf(
                Transaction("gallery-trip", TransactionType.EXPENSE, 18_000, "Transportasi", "Kereta pagi", at),
                Transaction("gallery-salary", TransactionType.INCOME, 5_000_000, "Gaji", "Gaji bulan ini", at),
                Transaction("gallery-transfer", TransactionType.TRANSFER, 200_000, TRANSFER_CATEGORY,
                    "Isi dompet", at, toAccountId = "gallery-wallet", fee = 2_500),
            ),
            subscriptions = listOf(
                Subscription("gallery-music", "Musik keluarga", 59_000, today, 30, today.plusDays(30), "bg-blue-200 text-blue-800"),
                Subscription("gallery-cloud", "Penyimpanan foto", 25_000, today, 30, today.plusDays(30), "bg-red-200 text-red-800"),
            ),
            categories = Categories.defaults(),
            notifications = listOf(AppNotification("gallery-reminder", "Ingat {name}", "Siapkan Rp {amount}.", 3, "08:00", listOf("gallery-music"))),
            notificationPreferences = NotificationPreferences(false),
            accounts = listOf(MoneyAccount(DEFAULT_ACCOUNT_ID, "Utama", 1_000_000), MoneyAccount("gallery-wallet", "Dompet")),
            templates = listOf(TransactionTemplate("gallery-favorite", TransactionType.EXPENSE, 18_000, "Transportasi", "Tiket favorit")),
            budgets = listOf(CategoryBudget("Transportasi", 500_000)),
        )
    }

    @Test fun primary() = gallery {
        shot("home-populated")
        scroll(hasText("Catat cepat")); shot("home-favorites")
        scroll(hasText("Transaksi terbaru")); shot("home-recent")
        tab("Riwayat"); visible(hasText("3 transaksi")); shot("history")
        tab("Langganan"); visible(hasText("Musik keluarga") and hasClickAction()); shot("subscriptions")
        scroll(hasText("Penyimpanan foto")); shot("subscriptions-bottom")
        tab("Laporan"); scroll(hasText("Arus kas")); visible(hasTestTag("report.net"), unmerged = true); shot("reports")
        scroll(hasText("Ekspor CSV", substring = true)); shot("reports-export")
        tab("Beranda"); settings(); shot("settings")
        tap("Akun"); visible(hasContentDescription("Tambah akun")); shot("accounts")
        scroll(hasContentDescription("Transfer dari Dompet")); shot("accounts-bottom")
        tap("Kembali"); tap("Anggaran"); visible(hasContentDescription("Tambah anggaran")); shot("budgets")
        scroll(hasText("Sisa Rp482.000")); shot("budgets-bottom")
        tap("Kembali"); scroll(hasText("Pengingat langganan") and hasClickAction()).performClick(); visible(hasText("Jadwal khusus")); shot("reminders")
        tap("Kembali"); scroll(hasText("Kategori") and hasClickAction()).performClick(); visible(hasContentDescription("Tambah kategori")); shot("categories")
        tap("Kembali"); scroll(hasText("Penyimpanan lokal")).performClick(); scroll(hasText("Pemulihan data")).performClick(); visible(hasText("Data saat ini")); shot("backup-primary")
        tap("Kembali")
        tap("Kembali"); scroll(hasText("Tentang Aureus")).performClick(); visible(hasText("Data dan privasi")); shot("about-primary")
        tap("Kembali"); scroll(hasText("Pembaruan")).performClick(); scroll(hasText("Periksa pembaruan")); shot("updater-primary")
    }

    @Test fun emptyDestinations() = gallery(empty = true) {
        shot("home-empty")
        scroll(hasContentDescription("Catat dengan suara")).performClick(); visible(hasText("Catat dengan suara") and isHeading()); shot("home-voice-category-picker"); back(hasText("Catat dengan suara") and isHeading(), hasText("Beranda") and isSelected())
        scroll(hasText(monthLabel(YearMonth.from(today))) and hasClickAction()).performClick(); visible(hasText("Periode ringkasan")); shot("home-month-picker"); back(hasText("Periode ringkasan"), hasText("Beranda") and isSelected())
        tap(hasText(monthLabel(YearMonth.from(today))) and hasClickAction()); visible(hasText("Total")); shot("home-period-picker"); back(hasText("Periode ringkasan"), hasText("Beranda") and isSelected())
        scroll(hasText("Kategori") and hasClickAction()).performClick()
        visible(hasText("Kelola kategori")); shot("home-expanded-categories"); back(hasText("Kelola kategori"), hasText("Beranda") and isSelected())
        tab("Riwayat"); visible(hasText("Belum ada transaksi")); shot("history-empty")
        tab("Laporan"); visible(hasText("Belum ada transaksi bulan ini")); shot("reports-empty")
        tab("Langganan"); visible(hasText("0 aktif")); shot("subscriptions-empty")
        tap("Pengingat langganan"); visible(hasText("Ingatkan 2 hari sebelumnya")).assertIsOff().assertIsEnabled(); shot("reminders-empty")
    }

    @Test fun review() = gallery {
        shot("home")
        tab("Laporan")
        scroll(hasText("Arus kas"))
        visible(hasTestTag("report.net"), unmerged = true)
        shot("report")
        tab("Riwayat")
        visible(hasTestTag("history.search"))
        tap("Tambah transaksi")
        scroll(hasText("Pengeluaran") and hasAnyAncestor(isPopup()) and hasClickAction()).performClick()
        tap("Semua kategori")
        scroll(hasText("Transportasi") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
        keys("9", "8", "7", "000")
        keyboard("keyboard", "back")
    }

    @Test fun entry() = gallery {
        tab("Riwayat"); tap("Tambah transaksi"); scroll(hasText("Pengeluaran") and hasAnyAncestor(isPopup()) and hasClickAction()).performClick()
        visible(hasText("Catat transaksi")); shot("entry-new")
        tap("Semua kategori"); visible(hasText("Kelola kategori")); shot("entry-category-picker")
        scroll(hasText("Transportasi") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick(); keys("1", "8", "000"); shot("entry-expense")
        keyboard("entry-keyboard", "entry-keyboard-dismissed")
        scroll(hasText("Hari ini"))
        tap("Hari ini"); visible(hasText("Tanggal transaksi") and isHeading()); shot("entry-date-picker"); back(hasText("Tanggal transaksi") and isHeading(), hasText("Catat transaksi"))
        tap("Utama"); visible(hasText("Kelola akun")); shot("entry-account-picker"); back(hasText("Kelola akun"), hasText("Catat transaksi"))
        device.pressBack(); visible(hasText("Riwayat") and isSelected()); shot("entry-discard")
        tap("Tambah transaksi"); scroll(hasText("Pemasukan") and hasAnyAncestor(isPopup()) and hasClickAction()).performClick()
        tap("Semua kategori"); scroll(hasText("Gaji") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
        keys("5", "000", "000"); shot("entry-income")
    }

    @Test fun voiceDenial() = gallery {
        scroll(hasText("Pengeluaran") and hasClickAction()).performClick(); tap("Transportasi")
        visible(hasText("Catat transaksi") and isHeading()); tap("Catat dengan suara")
        val deny = By.res(Pattern.compile(".*permissioncontroller:id/permission_deny_button"))
        checkNotNull(device.wait(Until.findObject(deny), TIMEOUT)).click()
        visible(hasText("Mikrofon belum diizinkan.", substring = true))
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        shot("voice-denied")
    }

    @Test fun history() = gallery {
        tab("Riwayat"); visible(hasText("3 transaksi")); tap("Kereta pagi")
        visible(hasText("Detail transaksi")); shot("history-detail")
        tap("Ubah atau hapus"); visible(hasText("Edit transaksi")); shot("entry-edit")
        scroll(hasText("Hapus transaksi")).performClick(); visible(hasText("Hapus transaksi?")); shot("transaction-delete-confirm"); tap("Batal")
        tap("Batal"); visible(hasText("3 transaksi"))
        val search = visible(hasTestTag("history.search"))
        search.performTextReplacement("Kereta"); search.performImeAction(); awaitIme(false)
        visible(hasText("1 transaksi")); shot("history-search")
        search.performTextReplacement("tidakditemukan"); search.performImeAction(); awaitIme(false)
        visible(hasText("Tidak ada transaksi yang cocok")); shot("history-no-results")
        tap("Hapus pencarian")
        for ((label, name) in listOf("Kategori" to "category", "Akun" to "account")) {
            tap("Filter"); scroll(hasText(label) and isHeading()); shot("history-filter-$name"); back(hasText("Filter transaksi"), hasTestTag("history.search"))
        }
        tap("Filter"); tap("Transfer"); tap("Lihat 1 transaksi"); visible(hasText("1 transaksi")); shot("history-transfers")
        tap("Isi dompet"); visible(hasText("Detail transaksi")); shot("transfer-detail")
    }

    @Test fun favoritesAndReport() = gallery {
        val favorite = hasText("Tiket favorit") and hasClickAction()
        scroll(favorite)
        ui.touchAboveDock(favorite)
        visible(hasText("Catat transaksi") and isHeading())
        scroll(hasTestTag("entry.description")).assertTextContains("Tiket favorit")
        visible(hasText("Simpan") and hasClickAction()).assertIsEnabled()
        scroll(hasText("Catat transaksi") and isHeading())
        visible(hasTestTag("entry.amount"), unmerged = true).assertTextContains("Rp18.000")
        shot("favorite-draft")
        back(hasText("Catat transaksi") and isHeading(), hasText("Beranda") and isSelected())
        tab("Laporan")
        val category = hasText("Transportasi") and hasClickAction()
        scroll(category)
        ui.touchAboveDock(category)
        visible(hasText("Transportasi") and hasContentDescription("Hapus filter Transportasi") and isSelected()); shot("report-drilldown")
    }

    @Test fun accountsAndBudgets() = gallery {
        settings(); tap("Akun"); tap("Tambah akun"); visible(hasText("Nama akun") and hasSetTextAction()); shot("account-add"); back(hasText("Nama akun") and hasSetTextAction(), hasContentDescription("Tambah akun") and hasClickAction())
        scroll(hasContentDescription("Edit akun Dompet")).performClick(); visible(hasText("Edit akun")); shot("account-edit"); back(hasText("Edit akun") and isHeading(), hasContentDescription("Tambah akun") and hasClickAction())
        scroll(hasContentDescription("Edit akun Dompet")).performClick(); scroll(hasText("Hapus") and hasClickAction()).performClick(); visible(hasText("Hapus akun?")); shot("account-delete-confirm"); tap("Batal"); back(hasText("Edit akun") and isHeading(), hasContentDescription("Tambah akun"))
        scroll(hasContentDescription("Transfer dari Utama")).performClick(); tap("Pilih tujuan")
        visible(hasText("Akun tujuan")); shot("transfer-destination-picker"); tap("Dompet")
        keys("2", "0", "0", "000"); tap("Biaya transfer"); keys("2", "5", "0", "0"); shot("transfer-fee")
        device.pressBack(); visible(hasText("Buang perubahan?")); tap("Buang")
        scroll(hasText("Anggaran")).performClick(); tap("Tambah anggaran"); visible(hasText("Batas per siklus") and hasSetTextAction()); shot("budget-add"); back(hasText("Batas per siklus") and hasSetTextAction(), hasContentDescription("Tambah anggaran") and hasClickAction())
        scroll(hasContentDescription("Edit anggaran Transportasi")).performClick(); visible(hasText("Edit anggaran")); shot("budget-edit"); back(hasText("Edit anggaran") and isHeading(), hasContentDescription("Tambah anggaran") and hasClickAction())
        scroll(hasContentDescription("Edit anggaran Transportasi")).performClick(); scroll(hasText("Hapus") and hasClickAction()).performClick(); visible(hasText("Hapus anggaran?")); shot("budget-delete-confirm"); tap("Batal"); back(hasText("Edit anggaran") and isHeading(), hasContentDescription("Tambah anggaran"))
        scroll(hasText("Awal siklus") and hasClickAction()).performClick(); visible(hasText("Awal siklus") and isHeading()); shot("budget-cycle")
    }

    @Test fun subscriptions() = gallery {
        tab("Langganan"); tap("Tambah langganan"); visible(hasText("Nama layanan") and hasSetTextAction()); shot("subscription-add")
        scroll(hasText("Catat pembayaran pertama")); shot("subscription-add-payment"); back(hasText("Nama layanan") and hasSetTextAction(), hasContentDescription("Pengingat langganan") and hasClickAction())
        scroll(hasText("Musik keluarga") and hasClickAction()).performClick(); scroll(hasText(" Ubah") and hasClickAction()).performClick(); visible(hasText("Ubah langganan")); shot("subscription-edit")
        scroll(hasText("Tagihan berikutnya") and hasClickAction()); shot("subscription-edit-dates"); back(hasText("Ubah langganan") and isHeading(), hasContentDescription("Pengingat langganan") and hasClickAction())
        scroll(hasContentDescription("Opsi lainnya")).performClick(); tap(" Hapus langganan"); visible(hasText("Hapus langganan?")); shot("subscription-delete-confirm"); tap("Batal")
        scroll(hasText("Urutkan") and hasClickAction()).performClick(); visible(hasText("Urutkan tagihan")); shot("subscription-reorder"); back(hasText("Urutkan tagihan"), hasText("Langganan") and isSelected())
        scroll(hasContentDescription("Opsi lainnya")).performClick(); visible(hasText("Pengingat") and hasClickAction()); shot("subscription-reminder-menu"); back(hasText("Pengingat") and hasClickAction(), hasText("Langganan") and isSelected())
        scroll(hasContentDescription("Pengingat langganan") and hasClickAction()).performClick()
        tap("Ubah"); visible(hasText("Hari lebih awal") and hasSetTextAction()); shot("reminder-timing")
        tap("Pilih langganan"); visible(hasText("Terapkan")); shot("reminder-assignment"); back(hasText("Terapkan"), hasText("Hari lebih awal") and hasSetTextAction())
        scroll(hasText("Pesan") and hasSetTextAction()); shot("reminder-message"); back(hasText("Pesan") and hasSetTextAction(), hasText("Jadwal khusus"))
        tap("Ubah"); visible(hasText("Ubah pengingat")); shot("reminder-edit"); back(hasText("Ubah pengingat") and isHeading(), hasText("Jadwal khusus"))
        scroll(hasContentDescription("Hapus pengingat Ingat {name}, H-3 pukul 08:00")).performClick()
        visible(hasText("Hapus pengingat?")); shot("reminder-delete-confirm")
    }

    @Test fun settingsDetails() = gallery {
        settings(); shot("settings-details")
        tap("Kategori"); visible(hasContentDescription("Tambah kategori")); shot("categories-expense")
        tap("Pemasukan"); shot("categories-income"); tap("Tambah kategori")
        visible(hasText("Nama kategori") and hasSetTextAction()); shot("category-add"); back(hasText("Nama kategori") and hasSetTextAction(), hasContentDescription("Tambah kategori") and hasClickAction())
        tap("Pengeluaran"); scroll(hasContentDescription("Edit kategori Transportasi")).performClick(); scroll(hasContentDescription("Hapus kategori Transportasi")).performClick()
        visible(hasText("Masih ada anggaran")); shot("category-budget-warning"); tap("Batal"); back(hasText("Edit kategori") and isHeading(), hasContentDescription("Tambah kategori"))
        scroll(hasContentDescription("Edit kategori Belanja")).performClick(); scroll(hasContentDescription("Hapus kategori Belanja")).performClick(); visible(hasText("Hapus kategori Belanja?")); shot("category-delete-confirm"); tap("Batal"); back(hasText("Edit kategori") and isHeading(), hasContentDescription("Tambah kategori"))
        tap("Kembali"); scroll(hasText("Tentang Aureus")).performClick(); visible(hasText("Data dan privasi")); shot("about")
        scroll(hasText("Instagram")); shot("about-bottom"); tap("Kembali")
        scroll(hasText("Pembaruan")).performClick(); scroll(hasText("Periksa pembaruan")); visible(hasText("Pembaruan Aureus")); shot("updater-idle")
    }

    @Test fun backupPreview() = gallery {
        settings(); scroll(hasText("Penyimpanan lokal")).performClick()
        scroll(hasText("Pemulihan data")).performClick(); visible(hasText("Data saat ini")); shot("backup")
        val resolver = app.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "aureus-gallery-preview.json")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                it.write(BackupCodec.encode(emptyLedger(), Instant.now()).toByteArray())
            }
            scroll(hasText("Pilih berkas cadangan")).performClick()
            device.pickBackup(app, uri)
            visible(hasText("Isi cadangan 7.0")); shot("restore-preview")
            scroll(hasText("Pulihkan cadangan")).performClick(); visible(hasText("Ganti semua data?")); shot("restore-confirm")
            tap(hasText("Batal") and hasAnyAncestor(isDialog()))
            ui.waitUntil("Confirmation dismissed", TIMEOUT) {
                ui.onAllNodesWithText("Ganti semua data?").fetchSemanticsNodes().isEmpty()
            }
            scroll(hasText("Batal")).performClick()
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
            visible(hasText("Data saat ini"))
            scroll(hasText("Pilih berkas cadangan")); shot("backup-file")
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun settings() {
        scroll(hasContentDescription("Pengaturan", substring = true)).performClick()
        visible(hasText("Kategori"))
    }
    private fun tab(label: String) = tap(hasText(label) and isSelectable())
    private fun tap(label: String) = tap((hasText(label) or hasContentDescription(label)) and hasClickAction())
    private fun tap(matcher: SemanticsMatcher) { visible(matcher).assertIsEnabled().performClick() }
    private fun keys(vararg keys: String) = keys.forEach { scroll(hasText(it) and hasClickAction()).performClick() }
    private fun await(matcher: SemanticsMatcher, unmerged: Boolean = false): SemanticsNodeInteraction {
        ui.waitUntil(matcher.description, TIMEOUT) { ui.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNode(matcher, useUnmergedTree = unmerged)
    }
    private fun visible(matcher: SemanticsMatcher, unmerged: Boolean = false) = await(matcher, unmerged).assertIsDisplayed()
    private fun scroll(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.waitForIdle()
        // Lazy lists do not compose distant rows until the list scrolls to them.
        if (ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) {
            await(matcher).performScrollTo()
        } else {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        }
        return visible(matcher)
    }
    private fun back(dismissed: SemanticsMatcher, destination: SemanticsMatcher) {
        device.pressBack()
        ui.waitUntil("Dismissed ${dismissed.description}", TIMEOUT) {
            ui.onAllNodes(dismissed).fetchSemanticsNodes().isEmpty()
        }
        val target = await(destination)
        if (!target.isDisplayed()) scroll(destination)
        target.assertIsDisplayed()
        assertEquals(app.packageName, device.currentPackageName)
    }
    private fun keyboard(open: String, dismissed: String) {
        val description = scroll(hasTestTag("entry.description"))
        description.performClick()
        awaitIme(true)
        description.performTextInput("Perjalanan ke stasiun")
        shot(open)
        device.pressBack()
        awaitIme(false)
        description.assertIsDisplayed().assertTextContains("Perjalanan ke stasiun")
        shot(dismissed)
    }
    private fun awaitIme(visible: Boolean) {
        ui.waitUntil("IME visible = $visible", TIMEOUT) {
            ui.runOnUiThread { ViewCompat.getRootWindowInsets(checkNotNull(activity).window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == visible }
        }
    }
    private fun shot(name: String) {
        ui.waitForIdle()
        ui.waitUntil("Window insets applied", TIMEOUT) {
            ui.runOnUiThread { ViewCompat.getRootWindowInsets(checkNotNull(activity).window.decorView) != null }
        }
        assertEquals(app.packageName, device.currentPackageName)
        val dark = if (name == "home" || name == "home-populated") false else null
        ScreenshotEvidence.capture(instrumentation, evidence, name, dark)
    }
    private companion object { const val TIMEOUT = 15_000L }
}
