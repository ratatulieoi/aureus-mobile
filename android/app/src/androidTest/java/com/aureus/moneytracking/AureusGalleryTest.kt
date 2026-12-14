package com.aureus.moneytracking

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.content.res.Configuration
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
import java.io.File
import java.time.LocalDate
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
            visible(hasText("Catat pengeluaran"))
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
        scroll(hasText("Favorit")); shot("home-favorites")
        scroll(hasText("Transaksi terbaru")); shot("home-recent")
        tab("Riwayat"); visible(hasText("3 transaksi")); shot("history")
        tab("Langganan"); visible(hasText("Musik keluarga") and hasClickAction()); shot("subscriptions")
        scroll(hasText("Penyimpanan foto")); shot("subscriptions-bottom")
        tab("Laporan"); visible(hasTestTag("report.net"), unmerged = true); shot("reports")
        scroll(hasText("Ekspor CSV")); shot("reports-export")
        tab("Beranda"); settings(); shot("settings")
        tap("Akun"); visible(hasText("Tambah akun")); shot("accounts")
        scroll(hasContentDescription("Transfer dari Dompet")); shot("accounts-bottom")
        tap("Kembali"); tap("Anggaran"); visible(hasText("Tambah anggaran")); shot("budgets")
        scroll(hasText("Sisa Rp482.000")); shot("budgets-bottom")
        tap("Kembali"); tap("Pengingat langganan"); visible(hasText("Jadwal pengingat")); shot("reminders")
        tap("Kembali"); tap("Kelola kategori"); visible(hasText("Tambah kategori")); shot("categories")
        tap("Kembali"); scroll(hasText("Cadangkan dan pulihkan")).performClick(); visible(hasText("Data saat ini")); shot("backup-primary")
        tap("Kembali"); scroll(hasText("Tentang Aureus")).performClick(); visible(hasText("Data dan privasi")); shot("about-primary")
        tap("Kembali"); scroll(hasText("Periksa pembaruan")); shot("updater-primary")
    }

    @Test fun emptyDestinations() = gallery(empty = true) {
        shot("home-empty")
        tap("Catat dengan suara"); visible(hasText("Batal") and hasAnyAncestor(isDialog())); shot("home-voice-category-picker"); back(hasText("Batal") and hasAnyAncestor(isDialog()), hasText("Catat pengeluaran"))
        tap("Hari ini"); visible(hasText("Pilih bulan")); shot("home-month-picker"); back(hasText("Pilih bulan"), hasText("Catat pengeluaran"))
        tap("Pilih rentang hari"); visible(hasText("Semua hingga hari ini")); shot("home-period-picker"); back(hasText("Semua hingga hari ini"), hasText("Catat pengeluaran"))
        scroll(hasText("Lihat semua kategori")).performClick()
        scroll(hasText("Tampilkan lebih sedikit")); shot("home-expanded-categories")
        tab("Riwayat"); visible(hasText("Belum ada transaksi")); shot("history-empty")
        tab("Laporan"); visible(hasText("Belum ada transaksi bulan ini")); shot("reports-empty")
        tab("Langganan"); visible(hasText("Belum ada langganan")); shot("subscriptions-empty")
        tap("Pengingat"); visible(hasText("Belum ada pengingat")); shot("reminders-empty")
    }

    @Test fun review() = gallery {
        shot("home")
        tab("Laporan")
        visible(hasTestTag("report.net"), unmerged = true)
        shot("report")
        tab("Riwayat")
        visible(hasTestTag("history.search"))
        tap("Tambah transaksi")
        tap("Pilih kategori")
        tap("Transportasi")
        keys("9", "8", "7", "000")
        keyboard("keyboard", "back")
    }

    @Test fun entry() = gallery {
        tap("Tambah transaksi"); visible(hasText("Transaksi baru")); shot("entry-new")
        tap("Pilih kategori"); visible(hasText("Kelola kategori")); shot("entry-category-picker")
        tap("Transportasi"); keys("1", "8", "000"); shot("entry-expense")
        keyboard("entry-keyboard", "entry-keyboard-dismissed")
        scroll(hasText("Hari ini"))
        tap("Hari ini"); visible(hasText("Tanggal lain") and hasSetTextAction()); shot("entry-date-picker"); back(hasText("Tanggal lain") and hasSetTextAction(), hasText("Transaksi baru"))
        tap("Utama"); visible(hasText("Kelola akun")); shot("entry-account-picker"); back(hasText("Kelola akun"), hasText("Transaksi baru"))
        scroll(hasText("Gunakan lagi")).performClick(); visible(hasText("Gunakan transaksi sebelumnya")); shot("entry-reuse"); back(hasText("Gunakan transaksi sebelumnya"), hasText("Transaksi baru"))
        device.pressBack(); visible(hasText("Buang perubahan?")); shot("entry-discard"); tap("Buang")
        tap("Tambah transaksi"); tap("Pemasukan"); tap("Pilih kategori"); tap("Gaji")
        keys("5", "000", "000"); shot("entry-income")
    }

    @Test fun voiceDenial() = gallery {
        tap(hasText("Transportasi") and hasText("1 transaksi") and hasClickAction())
        visible(hasText("Pengeluaran") and isHeading()); tap("Catat dengan suara")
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
        tap("Kembali"); visible(hasText("3 transaksi"))
        val search = visible(hasTestTag("history.search"))
        search.performTextReplacement("Kereta"); search.performImeAction(); awaitIme(false)
        visible(hasText("1 transaksi")); shot("history-search")
        search.performTextReplacement("tidakditemukan"); search.performImeAction(); awaitIme(false)
        visible(hasText("Tidak ada transaksi yang cocok")); shot("history-no-results")
        tap("Hapus pencarian")
        for ((label, name) in listOf("Kategori" to "category", "Akun" to "account")) {
            tap(label); visible(hasText("Batal") and hasAnyAncestor(isDialog())); shot("history-filter-$name"); back(hasText("Batal") and hasAnyAncestor(isDialog()), hasTestTag("history.search"))
        }
        tap("Transfer"); visible(hasText("1 transaksi")); shot("history-transfers")
        tap("Isi dompet"); visible(hasText("Detail transaksi")); shot("transfer-detail")
    }

    @Test fun favoritesAndReport() = gallery {
        val favorite = hasText("Tiket favorit") and hasClickAction()
        scroll(favorite)
        ui.touchAboveDock(favorite)
        visible(hasText("Transaksi baru") and isHeading())
        scroll(hasTestTag("entry.description")).assertTextContains("Tiket favorit")
        visible(hasText("Simpan") and hasClickAction()).assertIsEnabled()
        scroll(hasText("Transaksi baru") and isHeading())
        visible(hasTestTag("entry.amount"), unmerged = true).assertTextContains("Rp18.000")
        shot("favorite-draft")
        back(hasText("Transaksi baru") and isHeading(), hasText("Catat pengeluaran"))
        tab("Laporan")
        val category = hasText("Transportasi") and hasClickAction()
        scroll(category)
        ui.touchAboveDock(category)
        visible(hasText("Kategori · Transportasi")); shot("report-drilldown")
    }

    @Test fun accountsAndBudgets() = gallery {
        settings(); tap("Akun"); tap("Tambah akun"); visible(hasText("Nama akun") and hasSetTextAction()); shot("account-add"); back(hasText("Nama akun") and hasSetTextAction(), hasText("Tambah akun") and hasClickAction())
        scroll(hasContentDescription("Edit akun Dompet")).performClick(); visible(hasText("Edit akun")); shot("account-edit"); back(hasText("Edit akun") and isHeading(), hasText("Tambah akun") and hasClickAction())
        scroll(hasContentDescription("Hapus akun Dompet")).performClick(); visible(hasText("Hapus akun?")); shot("account-delete-confirm"); tap("Batal")
        scroll(hasContentDescription("Transfer dari Utama")).performClick(); tap("Pilih akun tujuan")
        visible(hasText("Akun tujuan")); shot("transfer-destination-picker"); tap("Dompet")
        keys("2", "0", "0", "000"); tap("Biaya transfer"); keys("2", "5", "0", "0"); shot("transfer-fee")
        device.pressBack(); visible(hasText("Buang perubahan?")); tap("Buang")
        scroll(hasText("Anggaran pengeluaran")).performClick(); tap("Tambah anggaran"); visible(hasText("Batas per siklus") and hasSetTextAction()); shot("budget-add"); back(hasText("Batas per siklus") and hasSetTextAction(), hasText("Tambah anggaran") and hasClickAction())
        scroll(hasContentDescription("Edit anggaran Transportasi")).performClick(); visible(hasText("Edit anggaran")); shot("budget-edit"); back(hasText("Edit anggaran") and isHeading(), hasText("Tambah anggaran") and hasClickAction())
        scroll(hasContentDescription("Hapus anggaran Transportasi")).performClick(); visible(hasText("Hapus anggaran?")); shot("budget-delete-confirm"); tap("Batal")
        scroll(hasText("Ubah tanggal mulai")).performClick(); visible(hasText("Tanggal mulai anggaran")); shot("budget-cycle")
    }

    @Test fun subscriptions() = gallery {
        tab("Langganan"); tap("Tambah"); visible(hasText("Nama layanan") and hasSetTextAction()); shot("subscription-add")
        scroll(hasText("Catat pembayaran pertama")); shot("subscription-add-payment"); back(hasText("Nama layanan") and hasSetTextAction(), hasText("Pengingat") and hasClickAction())
        scroll(hasText("Musik keluarga") and hasClickAction()).performClick(); visible(hasText("Ubah langganan")); shot("subscription-edit")
        scroll(hasText("Jatuh tempo berikutnya") and hasSetTextAction()); shot("subscription-edit-dates"); back(hasText("Jatuh tempo berikutnya") and hasSetTextAction(), hasText("Pengingat") and hasClickAction())
        scroll(hasContentDescription("Hapus langganan Musik keluarga")).performClick(); visible(hasText("Hapus langganan?")); shot("subscription-delete-confirm"); tap("Batal")
        scroll(hasContentDescription("Ubah urutan Musik keluarga")).performClick(); visible(hasText("Posisi baru") and hasSetTextAction()); shot("subscription-reorder"); back(hasText("Posisi baru") and hasSetTextAction(), hasText("Langganan") and isSelected())
        scroll(hasContentDescription("1 pengingat Musik keluarga")).performClick(); visible(hasText("Kelola pengingat")); shot("subscription-reminder-menu"); back(hasText("Kelola pengingat"), hasText("Langganan") and isSelected())
        scroll(hasText("Pengingat") and hasClickAction()).performClick()
        tap("Tambah"); visible(hasText("Hari lebih awal") and hasSetTextAction()); shot("reminder-add")
        tap("Pilih langganan"); visible(hasText("Terapkan")); shot("reminder-assignment"); back(hasText("Terapkan"), hasText("Hari lebih awal") and hasSetTextAction())
        scroll(hasText("Pesan") and hasSetTextAction()); shot("reminder-message"); back(hasText("Pesan") and hasSetTextAction(), hasText("Jadwal pengingat"))
        tap("Ubah"); visible(hasText("Ubah pengingat")); shot("reminder-edit"); back(hasText("Ubah pengingat") and isHeading(), hasText("Jadwal pengingat"))
        scroll(hasContentDescription("Hapus pengingat Ingat {name}, H-3 pukul 08:00")).performClick()
        visible(hasText("Hapus pengingat?")); shot("reminder-delete-confirm")
    }

    @Test fun settingsDetails() = gallery {
        settings(); tap("Tema"); visible(hasText("Terang")); shot("theme-picker"); back(hasText("Terang"), hasText("Kelola kategori"))
        tap("Kelola kategori"); visible(hasText("Tambah kategori")); shot("categories-expense")
        tap("Pemasukan"); shot("categories-income"); tap("Tambah kategori")
        visible(hasText("Nama kategori") and hasSetTextAction()); shot("category-add"); back(hasText("Nama kategori") and hasSetTextAction(), hasText("Tambah kategori") and hasClickAction())
        tap("Pengeluaran"); scroll(hasContentDescription("Hapus kategori Transportasi")).performClick()
        visible(hasText("Masih ada anggaran")); shot("category-budget-warning"); tap("Batal")
        scroll(hasContentDescription("Hapus kategori Belanja")).performClick(); visible(hasText("Hapus kategori?")); shot("category-delete-confirm"); tap("Batal")
        tap("Kembali"); scroll(hasText("Tentang Aureus")).performClick(); visible(hasText("Data dan privasi")); shot("about")
        scroll(hasText("Instagram")); shot("about-bottom"); tap("Kembali")
        scroll(hasText("Periksa pembaruan")); visible(hasText("Pembaruan Aureus")); shot("updater-idle")
    }

    @Test fun backupPreview() = gallery {
        settings(); scroll(hasText("Cadangkan dan pulihkan")).performClick(); visible(hasText("Data saat ini")); shot("backup")
        val resolver = app.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "aureus-gallery-preview.json")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                it.write("""{"version":"2.0","exportDate":"2025-01-01T00:00:00.000Z","transactionCount":0,"transactions":[]}""".toByteArray())
            }
            scroll(hasText("Pilih berkas cadangan")).performClick()
            device.pickBackup(app, uri)
            visible(hasText("Isi cadangan 2.0")); shot("restore-preview")
            scroll(hasText("Pulihkan cadangan")).performClick(); visible(hasText("Ganti semua data?")); shot("restore-confirm")
            tap(hasText("Batal") and hasAnyAncestor(isDialog()))
            ui.waitUntil("Confirmation dismissed", TIMEOUT) {
                ui.onAllNodesWithText("Ganti semua data?").fetchSemanticsNodes().isEmpty()
            }
            scroll(hasText("Batal")).performClick()
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
            visible(hasText("Data saat ini"))
            scroll(hasText("Arsip asli")); shot("backup-archive")
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun settings() {
        scroll(hasContentDescription("Pengaturan")).performClick()
        visible(hasText("Kelola kategori"))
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
        val dark = if (name == "home" || name == "home-populated") {
            (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        } else null
        ScreenshotEvidence.capture(instrumentation, evidence, name, dark)
    }
    private companion object { const val TIMEOUT = 15_000L }
}
