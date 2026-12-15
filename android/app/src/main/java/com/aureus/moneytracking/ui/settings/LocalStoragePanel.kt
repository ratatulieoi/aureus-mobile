package com.aureus.moneytracking.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.storage.FolderProblem
import com.aureus.moneytracking.storage.FolderReview
import com.aureus.moneytracking.storage.LocalStorage
import com.aureus.moneytracking.storage.StorageStatus
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LocalStorageGate(state: ScreenState, actions: AppActions, content: @Composable () -> Unit) {
    val storage = LocalStorage.get(LocalContext.current)
    val status by storage.status.collectAsStateWithLifecycle()
    val current = status
    when {
        current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        current.welcome -> StorageOptions(state, actions, storage, current)
        else -> {
            Column(Modifier.fillMaxSize()) {
                if (current.issue != null) {
                    InlineError(
                        "Periksa Penyimpanan lokal. Data perangkat tetap tersimpan.",
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(horizontal = PageGutter, vertical = 4.dp),
                    )
                }
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
    }
}

@Composable
internal fun LocalStoragePanel(state: ScreenState, actions: AppActions) {
    val storage = LocalStorage.get(LocalContext.current)
    val status by storage.status.collectAsStateWithLifecycle()
    status?.let { StorageOptions(state, actions, storage, it) }
}

@Composable
private fun StorageOptions(state: ScreenState, actions: AppActions, storage: LocalStorage, status: StorageStatus) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var advanced by rememberSaveable { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf<Pair<Boolean, LedgerState.Ready>?>(null) }
    var review by remember { mutableStateOf<FolderReview?>(null) }
    var rescue by remember { mutableStateOf<LedgerState.Ready?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enabled = !working && !state.busy && waiting == null && rescue == null
    fun work(block: suspend () -> Unit) {
        working = true
        error = null
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: FolderProblem) { error = problem.message }
            catch (_: Exception) { error = "Berkas tidak dapat disimpan. Periksa izin dan ruang penyimpanan." }
            finally { working = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val request = waiting
        waiting = null
        if (tree != null) {
            if (request == null || request.second !== state.ready) error = "Pilih kembali folder. Proses terputus atau data berubah."
            else work { review = storage.pick(tree, request.second, request.first) }
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val ready = rescue
        rescue = null
        if (uri != null) {
            if (ready == null || ready !== state.ready) error = "Pilih kembali lokasi salinan. Data berubah atau proses terputus."
            else work { BackupFiles(context).saveBackup(uri, ready.snapshot) }
        }
    }
    fun pick(open: Boolean) {
        error = null
        waiting = open to state.ready
        try { picker.launch(null) } catch (_: Exception) {
            waiting = null
            error = "Pemilih folder Android tidak tersedia."
        }
    }
    val selected = review
    if (selected != null && selected.expected === state.ready) {
        PreviewPage(
            remember(selected) { RestoreReview(selected.book.preview, selected.expected) }, actions, state.busy,
            onCancel = { review = null },
            openFolder = {
                actions.write("Data folder dipulihkan") { storage.restore(selected) }
            },
        )
        return
    }
    if (selected != null) SideEffect {
        review = null
        error = "Data berubah. Buka kembali folder untuk memeriksanya."
    }
    if (advanced) {
        BackupPage(state.ready, actions, state.busy, onBack = { advanced = false })
        return
    }
    BackHandler(enabled = working) {}
    if (disconnect) AlertDialog(
        onDismissRequest = { disconnect = false },
        title = { Text("Tutup folder?") },
        text = { Text("Data perangkat tetap ada. Aureus tidak akan memperbarui berkas di folder ini lagi.") },
        dismissButton = { TextButton({ disconnect = false }) { Text("Batal") } },
        confirmButton = { TextButton({ disconnect = false; work { storage.device(state.ready) } }) { Text("Tutup folder") } },
    )
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = PageGutter).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (status.welcome) {
            AwanArt("aureus", Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp).size(76.dp))
            ScreenHeader("Selamat datang di Aureus")
            SupportingText("Pilih folder pribadi. Aureus menyimpan seluruh data dan laporan CSV secara otomatis di folder Aureus. Kedua berkas tidak terenkripsi.")
        } else {
            ScreenHeader("Penyimpanan lokal", onBack = { if (!working) actions.back() })
            SectionLabel(status.folder ?: "Hanya di perangkat ini")
            SnapshotSummary(state.snapshot)
            if (status.folder != null && !status.saving && status.issue == null) SupportingText("Data dan CSV tersimpan di folder.")
        }
        if (working || status.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { InlineError(it) }
        status.issue?.let { issue ->
            InlineError(issue)
            FileButton("Coba lagi", enabled) { error = null; actions.retry() }
            FileButton("Simpan salinan data", enabled) {
                rescue = state.ready
                try { saver.launch("Perubahan.aureus") } catch (_: Exception) {
                    rescue = null
                    error = "Pemilih berkas Android tidak tersedia."
                }
            }
        }
        if (status.folder == null || status.issue != null) {
            PrimaryButton(if (status.welcome) "Mulai baru" else "Simpan ke folder", { pick(false) }, enabled = enabled)
        }
        FileButton("Buka data lama", enabled) { pick(true) }
        if (status.folder == null) {
            if (status.welcome) FileButton("Hanya di perangkat ini", enabled) { work { storage.device(state.ready) } }
            SupportingText("Tanpa folder, data akan hilang jika Anda menghapus aplikasi atau data aplikasi.")
        } else {
            SectionLabel("Data.aureus")
            SupportingText("Setelah memasang ulang Aureus, pilih Buka data lama lalu pilih folder ini untuk memulihkan data dan pengaturan.")
            SectionLabel("Transaksi.csv")
            SupportingText("Laporan semua bulan. Perubahan pada CSV tidak masuk ke Aureus. Kedua berkas tidak terenkripsi. Simpan di folder pribadi.")
            FileButton("Tutup folder", enabled) { disconnect = true }
        }
        TextButton({ advanced = true }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Pemulihan dan arsip") }
    }
}
