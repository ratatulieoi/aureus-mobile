package com.aureus.moneytracking

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.domain.emptyLedger
import java.io.File
import java.time.Instant
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AureusRuntimeTest {
    @get:Rule(order = 0) val ui = createAndroidComposeRule<MainActivity>()

    // The runner's screenshot after ActivityScenario teardown only shows the launcher.
    @get:Rule(order = 1)
    val failureFrame: TestWatcher = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) {
            if (!device.takeScreenshot(File(evidence, "${description.methodName}-failure.png"))) {
                e.addSuppressed(AssertionError("Could not capture the failing screen"))
            }
        }
    }
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext
    private val evidence by lazy { File(checkNotNull(app.getExternalFilesDir(null)), "evidence").apply { mkdirs() } }

    @Before
    fun home() {
        assertEquals("en-US", Resources.getSystem().configuration.locales[0].toLanguageTag())
        assertEquals("id-ID", ui.activity.resources.configuration.locales[0].toLanguageTag())
        ui.waitUntil(TIMEOUT) {
            ui.onAllNodes(hasText("Hanya di perangkat ini") or hasText("Beranda")).fetchSemanticsNodes().isNotEmpty()
        }
        if (ui.onAllNodesWithText("Hanya di perangkat ini").fetchSemanticsNodes().isNotEmpty()) {
            scroll(hasText("Hanya di perangkat ini")).performClick()
        }
        visible(hasText("Aureus"))
        visible(hasText("Beranda") and isSelected())
        assertEquals(app.packageName, device.currentPackageName)
    }

    @Test
    fun coreFlows() {
        ui.onNodeWithTag("home.list").performScrollToNode(hasText("Belum ada transaksi hari ini."))
        scroll(hasText("Pengeluaran") and hasText("Rp0"))
        visible(hasText("Pemasukan") and hasText("Rp0"))

        tap("Pengeluaran")
        tap("Transportasi")
        visible(hasText("Simpan")).assertIsNotEnabled()
        tap("Catat dengan suara")
        val deny = By.res(Pattern.compile(".*permissioncontroller:id/permission_deny_button"))
        checkNotNull(device.wait(Until.findObject(deny), TIMEOUT)) { "No microphone permission dialog" }.click()
        visible(hasText("Mikrofon belum diizinkan.", substring = true))
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        keys("1", "2", "000", "+", "5", "0", "0")
        amount("entry.amount", "Rp12.500")
        describe("Tiket pagi")
        tap("Simpan")
        scroll(hasText("Pengeluaran") and hasText("Rp12.500"))

        tab("Riwayat")
        edit("Tiket pagi")
        tap("Kosongkan jumlah")
        keys("1", "8", "000")
        describe(TRIP)
        tap("Simpan perubahan")
        visible(hasText(TRIP) and hasText("−Rp18.000"))
        ui.onNodeWithText("Tiket pagi").assertDoesNotExist()
        addAndDeleteTemporaryExpense()

        tab("Beranda")
        scroll(hasText("Pemasukan") and hasClickAction()).performClick()
        tap("Gaji")
        keys("1", "0", "000")
        describe("Gaji proyek")
        tap("Simpan")
        scroll(hasText("Pemasukan") and hasText("Rp10.000"))
        scroll(hasContentDescription("Pengaturan", substring = true)).performClick()
        checkSettings()
        transferAndBudget()
        scroll(hasContentDescription("Kembali")).performClick()
        tab("Langganan")
        visible(hasText("0 aktif"))
        tap("Pengingat langganan")
        visible(hasText("Ingatkan 2 hari sebelumnya")).assertIsOff().assertIsEnabled()
        tap("Kembali")
        tab("Riwayat")
        checkHistory()
        val search = visible(hasTestTag("history.search"))
        search.performTextReplacement("stasiun")
        search.performImeAction()
        visible(hasText("1 transaksi"))
        visible(hasText(TRIP) and hasText("−Rp18.000"))
        visible(hasText("Selisih") and hasText("−Rp18.000"))
        ui.onNodeWithText("Gaji proyek").assertDoesNotExist()
        tap(TRIP)
        scroll(hasContentDescription("Tambahkan ke favorit")).performClick()
        ui.waitUntil("Favorit disimpan", TIMEOUT) {
            ui.onAllNodesWithText("Detail transaksi").fetchSemanticsNodes().isEmpty()
        }
        search.performTextReplacement("tidakditemukan")
        search.performImeAction()
        visible(hasText("Tidak ada transaksi yang cocok"))
        tap("Hapus pencarian")
        checkHistory()
    }

    // CI force-stops the process after coreFlows. Do not clear or reseed the ledger.
    @Test
    fun persistedInteractions() {
        scroll(hasText("Pengeluaran") and hasText("Rp18.500"))
        scroll(hasText("Pemasukan") and hasText("Rp10.000"))
        for (label in listOf("Beranda", "Riwayat", "Langganan", "Laporan")) {
            readable(hasText(label) and hasAnyAncestor(isSelectable()))
        }
        val favorite = hasText(TRIP) and hasText("Rp18.000") and hasClickAction()
        ui.onNodeWithTag("home.list").performScrollToNode(hasText("Catat cepat"))
        scroll(favorite)
        ui.touchAboveDock(favorite)
        visible(hasText("Catat transaksi") and isHeading())
        scroll(hasTestTag("entry.description")).assertTextContains(TRIP)
        amount("entry.amount", "Rp18.000")
        visible(hasText("Simpan") and hasClickAction()).assertIsEnabled()
        device.pressBack()
        visible(hasText("Beranda") and isSelected())
        report()
        val category = hasText("Transportasi") and hasClickAction()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(category)
        ui.touchAboveDock(category)
        visible(hasText("Transportasi") and hasContentDescription("Hapus filter Transportasi") and isSelected())
        visible(hasText(TRIP) and hasText("−Rp18.000"))
        scroll(hasText("Reset")).performClick()
        tab("Riwayat")
        checkHistory()
        tap("Tambah transaksi")
        scroll(hasText("Pengeluaran") and hasAnyAncestor(isPopup()) and hasClickAction()).performClick()
        tap("Semua kategori")
        scroll(hasText("Transportasi") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
        keys("9", "8", "7", "000")
        amount("entry.amount", "Rp987.000")
        val field = scroll(hasTestTag("entry.description"))
        field.performClick()
        awaitIme(true)
        field.performTextInput("Perjalanan ke stasiun")
        field.assertIsDisplayed().assertTextContains("Perjalanan ke stasiun")
        readable(hasText("Simpan"))
        device.pressBack()
        awaitIme(false)
        field.assertIsDisplayed().assertTextContains("Perjalanan ke stasiun")
        readable(hasText("Simpan"))
        device.pressBack()
        visible(hasText("Riwayat") and isSelected())
        ui.onNode(hasText("Perjalanan ke stasiun")).assertDoesNotExist()
        checkHistory()
    }

    private fun addAndDeleteTemporaryExpense() {
        tap("Tambah transaksi")
        scroll(hasText("Pengeluaran") and hasAnyAncestor(isPopup()) and hasClickAction()).performClick()
        tap("Semua kategori")
        scroll(hasText("Belanja") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
        keys("7", "000")
        describe("Belanja sementara")
        tap("Simpan")
        visible(hasText("Selisih") and hasText("−Rp25.000"))
        edit("Belanja sementara")
        tap("Hapus transaksi")
        visible(hasText("Hapus transaksi?"))
        visible(hasText("Batal") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Hapus transaksi?").assertDoesNotExist()
        visible(hasTestTag("entry.description")).assertTextContains("Belanja sementara")
        scroll(hasContentDescription("Batal")).performClick()
        visible(hasText("Riwayat") and isSelected())
        visible(hasText("Selisih") and hasText("−Rp25.000"))
        visible(hasText("Belanja sementara") and hasText("−Rp7.000"))
        edit("Belanja sementara")
        tap("Hapus transaksi")
        tap("Hapus")
        visible(hasText("1 transaksi"))
        visible(hasText("Selisih") and hasText("−Rp18.000"))
        ui.onNodeWithText("Belanja sementara").assertDoesNotExist()
    }

    private fun transferAndBudget() {
        scroll(hasText("Akun")).performClick()
        tap("Tambah akun")
        visible(hasText("Nama akun") and hasSetTextAction()).performTextReplacement("Dompet")
        tap("Simpan")
        visible(hasText("Dompet") and hasText("Rp0"))
        tap("Transfer dari Tunai")
        tap("Pilih tujuan")
        tap("Dompet")
        keys("2", "000")
        tap("Biaya transfer")
        keys("5", "0", "0")
        amount("entry.fee", "Biaya Rp500")
        amount("entry.amount", "Rp2.000")
        tap("Simpan")
        visible(hasText("Tunai") and hasText("−Rp10.500"))
        visible(hasText("Dompet") and hasText("Rp2.000"))
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Anggaran") and hasClickAction())
        tap("Anggaran")
        tap("Tambah anggaran")
        tap("Transportasi")
        val limit = scroll(hasText("Batas per siklus") and hasSetTextAction())
        limit.performTextReplacement("50000")
        limit.performImeAction()
        tap("Simpan")
        visible(hasText("Rp18.000 dari Rp50.000") and hasText("Transportasi"))
        visible(hasText("Sisa Rp32.000"))
        tap("Kembali")
        visible(hasContentDescription("Transfer dari Tunai") and hasClickAction())
        tap("Kembali")
        visible(hasText("Kategori"))
    }

    private fun checkSettings() {
        scroll(hasText("Efek suara")).performClick()
        visible(hasText("Efek suara") and isOff()).assertIsOff().performClick()
        visible(hasText("Efek suara") and isOn()).assertIsOn()
        scroll(hasText("Pembaruan")).performClick()
        scroll(hasText("Periksa pembaruan")).assertHasClickAction()
        visible(hasText("Pembaruan Aureus"))
        visible(hasText("Versi terpasang ", substring = true))
        tap("Kembali")
        scroll(hasText("Penyimpanan lokal")).performClick()
        scroll(hasText("Pemulihan data")).performClick()
        previewBackup()
        tap("Kembali")
        tap("Kembali")
        scroll(hasText("Kategori"))
    }

    private fun previewBackup() {
        check(Build.VERSION.SDK_INT >= 29)
        val resolver = app.contentResolver
        val name = "preview.json"
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        }))
        try {
            // A different row count makes an accidental restore observable after cancellation.
            val json = BackupCodec.encode(emptyLedger(), Instant.now())
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(json.toByteArray()) }
            visible(hasText("2 transaksi, 1 akun", substring = true))
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pilih berkas cadangan"))
            tap("Pilih berkas cadangan")
            device.pickBackup(app, uri)
            visible(hasText("Isi cadangan 7.0"))
            visible(hasText("0 transaksi, 1 akun", substring = true))
            visible(hasText("2 transaksi, 1 akun", substring = true))
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Pulihkan cadangan"))
            tap("Pulihkan cadangan")
            visible(hasText("Ganti semua data?"))
            visible(hasText("Batal") and hasAnyAncestor(isDialog())).performClick()
            ui.waitUntil("Confirmation dismissed", TIMEOUT) {
                ui.onAllNodesWithText("Ganti semua data?").fetchSemanticsNodes().isEmpty()
            }
            scroll(hasText("Batal")).performClick()
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
            visible(hasText("Data saat ini"))
            visible(hasText("2 transaksi, 1 akun", substring = true))
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun checkHistory() {
        visible(hasText("3 transaksi"))
        visible(hasText("Selisih") and hasText("−Rp8.500"))
    }

    private fun report() {
        tab("Laporan")
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Arus kas"))
        amount("report.net", "−Rp8.500")
        amount("report.income", "Rp10.000")
        amount("report.expense", "Rp18.500")
    }

    private fun edit(description: String) {
        tap(description)
        visible(hasText("Detail transaksi"))
        tap("Ubah atau hapus")
        visible(hasText("Edit transaksi"))
    }

    private fun keys(vararg keys: String) = keys.forEach { scroll(hasText(it) and hasClickAction()).performClick() }

    private fun describe(text: String) {
        val field = scroll(hasTestTag("entry.description"))
        field.performTextReplacement(text)
        field.assertTextContains(text).performImeAction()
        awaitIme(false)
    }

    private fun tab(label: String) {
        val tab = visible(hasText(label) and isSelectable())
        tab.performClick().assertIsSelected()
    }

    private fun tap(label: String) {
        visible((hasText(label) or hasContentDescription(label)) and hasClickAction()).assertIsEnabled().performClick()
    }

    private fun await(matcher: SemanticsMatcher, unmerged: Boolean = false): SemanticsNodeInteraction {
        ui.waitUntil(matcher.description, TIMEOUT) {
            ui.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
        }
        return ui.onNode(matcher, useUnmergedTree = unmerged)
    }

    private fun visible(matcher: SemanticsMatcher) = await(matcher).assertIsDisplayed()
    private fun scroll(matcher: SemanticsMatcher) = await(matcher).performScrollTo().assertIsDisplayed()

    private fun amount(tag: String, expected: String) {
        val matcher = hasTestTag(tag) and hasText(expected)
        await(matcher, unmerged = true).performScrollTo()
        readable(matcher)
    }

    private fun readable(matcher: SemanticsMatcher) {
        val text = ui.onNode(matcher, useUnmergedTree = true).assertIsDisplayed()
        val node = text.fetchSemanticsNode()
        val bounds = node.boundsInWindow
        val label = matcher.description
        assertTrue("Clipped $label: $bounds vs ${node.size}", bounds.width + 1 >= node.size.width && bounds.height + 1 >= node.size.height)
        val results = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { layout ->
            assertTrue("No text layout for $label", layout(results) && results.isNotEmpty())
        }
        for (result in results) {
            val paragraph = result.multiParagraph
            assertFalse(
                "Overflow $label: ${result.size}, paragraph ${paragraph.width} × ${paragraph.height}, " +
                    "exceeded lines=${paragraph.didExceedMaxLines}, constraints=${result.layoutInput.constraints}",
                result.hasVisualOverflow,
            )
        }
    }

    private fun awaitIme(visible: Boolean) {
        val view = ui.activity.window.decorView
        ui.waitUntil("IME visible = $visible", TIMEOUT) {
            ui.runOnUiThread { ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == visible }
        }
    }

    private companion object {
        const val TIMEOUT = 15_000L
        const val TRIP = "Kereta ke stasiun"
    }
}
