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
        tap("Catat dengan suara"); visible(hasText("Batal") and hasAnyAncestor(isDialog())); shot("home-voice-category-picker"); back()
        tap("Hari ini"); visible(hasText("Pilih bulan")); shot("home-month-picker"); back()
        tap("Pilih rentang hari"); visible(hasText("Semua hingga hari ini")); shot("home-period-picker"); back()
        scroll(hasText("Lihat semua kategori")).performClick()
        scroll(hasText("Tampilkan lebih sedikit")); shot("home-expanded-categories")
        tab("Riwayat"); visible(hasText("Belum ada transaksi")); shot("history-empty")
        tab("Laporan"); visible(hasText("Belum ada transaksi bulan ini")); shot("reports-empty")
        tab("Langganan"); visible(hasText("Belum ada langganan")); shot("subscriptions-empty")
        tap("Pengingat"); visible(hasText("Belum ada pengingat")); shot("reminders-empty")
    }

    @Test fun entry() = gallery {
        tap("Tambah transaksi"); visible(hasText("Transaksi baru")); shot("entry-new")
        tap("Pilih kategori"); visible(hasText("Kelola kategori")); shot("entry-category-picker")
        tap("Transportasi"); keys("1", "8", "000"); shot("entry-expense")
        val description = scroll(hasTestTag("entry.description"))
        description.performClick(); awaitIme(true)
        description.performTextInput("Perjalanan ke stasiun"); shot("entry-keyboard")
        back(); awaitIme(false); shot("entry-keyboard-dismissed")
        scroll(hasText("Hari ini"))
        tap("Hari ini"); visible(hasText("Tanggal lain") and hasSetTextAction()); shot("entry-date-picker"); back()
        tap("Utama"); visible(hasText("Kelola akun")); shot("entry-account-picker"); back()
        scroll(hasText("Gunakan lagi")).performClick(); visible(hasText("Gunakan transaksi sebelumnya")); shot("entry-reuse"); back()
        back(); visible(hasText("Buang perubahan?")); shot("entry-discard"); tap("Buang")
        tap("Tambah transaksi"); tap("Pemasukan"); tap("Pilih kategori"); tap("Gaji")
        keys("5", "000", "000"); shot("entry-income")
    }

    @Test fun voiceDenial() = gallery {
        tap("Transportasi"); tap("Catat dengan suara")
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
        for ((label, name) in listOf("Jenis" to "type", "Kategori" to "category", "Akun" to "account")) {
            tap(label); visible(hasText("Batal") and hasAnyAncestor(isDialog())); shot("history-filter-$name"); back()
        }
        tap("Jenis"); tap("Transfer"); visible(hasText("1 transaksi")); shot("history-transfers")
        tap("Isi dompet"); visible(hasText("Detail transaksi")); shot("transfer-detail")
    }

    @Test fun favoritesAndReport() = gallery {
        scroll(hasText("Tiket favorit")).performClick(); visible(hasText("Transaksi baru")); shot("favorite-draft"); back()
        tab("Laporan"); scroll(hasText("Transportasi") and hasClickAction()).performClick()
        visible(hasText("Kategori · Transportasi")); shot("report-drilldown")
    }

    @Test fun accountsAndBudgets() = gallery {
        settings(); tap("Akun"); tap("Tambah akun"); visible(hasText("Nama akun") and hasSetTextAction()); shot("account-add"); back()
        scroll(hasContentDescription("Edit akun Dompet")).performClick(); visible(hasText("Edit akun")); shot("account-edit"); back()
        scroll(hasContentDescription("Hapus akun Dompet")).performClick(); visible(hasText("Hapus akun?")); shot("account-delete-confirm"); tap("Batal")
        scroll(hasContentDescription("Transfer dari Utama")).performClick(); tap("Pilih akun tujuan")
        visible(hasText("Akun tujuan")); shot("transfer-destination-picker"); tap("Dompet")
        keys("2", "0", "0", "000"); tap("Biaya transfer"); keys("2", "5", "0", "0"); shot("transfer-fee")
        back(); visible(hasText("Buang perubahan?")); tap("Buang")
        scroll(hasText("Anggaran pengeluaran")).performClick(); tap("Tambah anggaran"); visible(hasText("Batas per siklus") and hasSetTextAction()); shot("budget-add"); back()
        scroll(hasContentDescription("Edit anggaran Transportasi")).performClick(); visible(hasText("Edit anggaran")); shot("budget-edit"); back()
        scroll(hasContentDescription("Hapus anggaran Transportasi")).performClick(); visible(hasText("Hapus anggaran?")); shot("budget-delete-confirm"); tap("Batal")
        scroll(hasText("Ubah tanggal mulai")).performClick(); visible(hasText("Tanggal mulai anggaran")); shot("budget-cycle")
    }

    @Test fun subscriptions() = gallery {
        tab("Langganan"); tap("Tambah"); visible(hasText("Nama layanan") and hasSetTextAction()); shot("subscription-add")
        scroll(hasText("Catat pembayaran pertama")); shot("subscription-add-payment"); back()
        scroll(hasText("Musik keluarga") and hasClickAction()).performClick(); visible(hasText("Ubah langganan")); shot("subscription-edit")
        scroll(hasText("Jatuh tempo berikutnya") and hasSetTextAction()); shot("subscription-edit-dates"); back()
        scroll(hasContentDescription("Hapus langganan Musik keluarga")).performClick(); visible(hasText("Hapus langganan?")); shot("subscription-delete-confirm"); tap("Batal")
        scroll(hasContentDescription("Ubah urutan Musik keluarga")).performClick(); visible(hasText("Posisi baru") and hasSetTextAction()); shot("subscription-reorder"); back()
        scroll(hasContentDescription("1 pengingat Musik keluarga")).performClick(); visible(hasText("Kelola pengingat")); shot("subscription-reminder-menu"); back()
        scroll(hasText("Pengingat") and hasClickAction()).performClick()
        tap("Tambah"); visible(hasText("Hari lebih awal") and hasSetTextAction()); shot("reminder-add")
        tap("Pilih langganan"); visible(hasText("Terapkan")); shot("reminder-assignment"); back()
        scroll(hasText("Pesan") and hasSetTextAction()); shot("reminder-message"); back()
        tap("Ubah"); visible(hasText("Ubah pengingat")); shot("reminder-edit"); back()
        scroll(hasContentDescription("Hapus pengingat Ingat {name}, H-3 pukul 08:00")).performClick()
        visible(hasText("Hapus pengingat?")); shot("reminder-delete-confirm")
    }

    @Test fun settingsDetails() = gallery {
        settings(); tap("Tema"); visible(hasText("Terang")); shot("theme-picker"); back()
        tap("Kelola kategori"); visible(hasText("Tambah kategori")); shot("categories-expense")
        tap("Pemasukan"); shot("categories-income"); tap("Tambah kategori")
        visible(hasText("Nama kategori") and hasSetTextAction()); shot("category-add"); back()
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
            checkNotNull(device.wait(Until.findObject(By.desc("Show roots")), TIMEOUT)).click()
            checkNotNull(device.wait(Until.findObject(By.text("Downloads")), TIMEOUT)).click()
            checkNotNull(device.wait(Until.findObject(By.text("aureus-gallery-preview.json")), TIMEOUT)).click()
            visible(hasText("Isi cadangan 2.0")); shot("restore-preview")
            scroll(hasText("Pulihkan cadangan")).performClick(); visible(hasText("Ganti semua data?")); shot("restore-confirm")
            tap(hasText("Batal") and hasAnyAncestor(isDialog())); back()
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
    private fun back() { assertTrue(device.pressBack()); ui.waitForIdle() }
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
        ScreenshotEvidence.capture(instrumentation, evidence, name)
    }
    private companion object { const val TIMEOUT = 15_000L }
}
