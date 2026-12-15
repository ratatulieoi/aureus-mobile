package com.aureus.moneytracking.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.ui.home.SkyBlue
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
    val welcome = status.welcome
    val background = if (welcome) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh
    Column(Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (welcome) WelcomeSky()
        Column(Modifier.then(if (welcome) Modifier.widthIn(max = 380.dp) else Modifier.statusBarsPadding())
            .fillMaxWidth().padding(horizontal = PageGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (welcome) {
                Text("Selamat datang di Aureus", Modifier.fillMaxWidth().semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, fontSize = 27.sp, textAlign = TextAlign.Center)
                Text("Pilih folder pribadi di perangkat ini. Aureus menyimpan data dan laporan CSV secara otomatis.",
                    Modifier.padding(bottom = 12.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                PreferenceHeader("Penyimpanan lokal", { if (!working) actions.back() })
                PreferencePanel {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.glyph_folder), null, Modifier.size(26.dp))
                        SectionLabel(status.folder ?: "Hanya di perangkat ini")
                    }
                    if (status.folder != null && !status.saving && status.issue == null) {
                        Text("Data dan CSV tersimpan di folder.", color = MaterialTheme.colorScheme.tertiary)
                    }
                    SnapshotSummary(state.snapshot)
                }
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
                PrimaryButton(if (welcome) "Mulai baru" else "Simpan ke folder", { pick(false) }, enabled = enabled)
            }
            Button(onClick = { pick(true) }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium, colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = Ink)) { Text("Buka data dari folder") }
            if (status.folder == null) {
                if (welcome) TextButton(onClick = { work { storage.device(state.ready) } },
                    modifier = Modifier.fillMaxWidth(), enabled = enabled) { Text("Hanya di perangkat ini") }
                Text("Berkas di folder tidak terenkripsi. Tanpa folder, data akan hilang jika Anda menghapus aplikasi atau data aplikasi.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (welcome) TextAlign.Center else TextAlign.Start)
            } else {
                PreferencePanel {
                    SectionLabel("Data.aureus")
                    SupportingText("Data keuangan dan pengaturan pencatatan. Setelah memasang ulang Aureus, pilih Buka data dari folder lalu pilih folder ini.")
                    SectionLabel("Transaksi.csv")
                    SupportingText("Laporan semua bulan. Perubahan di CSV tidak masuk ke Aureus. Aplikasi memperbarui berkas ini secara otomatis.")
                }
                SupportingText("Kedua berkas tidak terenkripsi. Simpan di folder pribadi.")
                FileButton("Tutup folder", enabled) { disconnect = true }
            }
            TextButton({ advanced = true }, Modifier.fillMaxWidth(), enabled = enabled) { Text("Pemulihan data") }
        }
    }
}

@Composable
private fun WelcomeSky() {
    val top = (LocalConfiguration.current.screenHeightDp * .12f).coerceIn(40f, 135f).dp
    Column(Modifier.fillMaxWidth().background(SkyBlue).statusBarsPadding().padding(top = top),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.padding(bottom = 15.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AwanArt("aureus", Modifier.size(44.dp))
            Text("Aureus", style = MaterialTheme.typography.headlineMedium, fontSize = 32.sp)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(390f / 135f).clipToBounds()) {
            val unit = maxWidth / 390
            AwanArt("sky-puff", Modifier.offset(unit * 5, unit * 3).size(unit * 88, unit * 27))
            AwanArt("sky-puff", Modifier.offset(unit * 265, unit * 7).size(unit * 69, unit * 22).graphicsLayer { scaleX = -1f })
            AwanArt("bank", Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(unit * 180))
        }
    }
}
