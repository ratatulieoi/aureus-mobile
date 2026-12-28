package com.aureus.moneytracking.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.storage.FolderProblem
import com.aureus.moneytracking.storage.LocalStorage
import com.aureus.moneytracking.storage.StorageStatus
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LocalStorageGate(state: ScreenState, actions: AppActions, onStoragePage: Boolean, content: @Composable () -> Unit) {
    val storage = LocalStorage.get(LocalContext.current)
    val status by storage.status.collectAsStateWithLifecycle()
    val current = status
    when {
        current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        current.choosingLocation -> StorageOptions(state, actions, storage, current)
        else -> {
            Column(Modifier.fillMaxSize()) {
                if (!onStoragePage && current.issue != null) {
                    InlineError(
                        when (current.backupState(state.ready)) {
                            BackupState.CsvFailed -> "Data tersimpan. Periksa CSV di Penyimpanan lokal."
                            BackupState.Local -> "Data hanya di aplikasi. Pilih folder di Penyimpanan lokal."
                            else -> "Gagal menyimpan ke folder. Periksa Penyimpanan lokal."
                        },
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
    // Check the actual files when the page opens, even if the app stayed in the foreground.
    LaunchedEffect(storage) {
        if (storage.status.value?.folder != null) storage.schedule(state.ready, state.zone)
    }
    status?.let { StorageOptions(state, actions, storage, it) }
}

private fun Context.viewCsv(uri: Uri) {
    fun view(type: String) = startActivity(
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
    )
    try {
        try { view("text/csv") } catch (_: ActivityNotFoundException) { view("text/plain") }
    } catch (_: ActivityNotFoundException) {
        throw FolderProblem("Pasang aplikasi pembaca CSV.")
    } catch (_: Exception) {
        throw FolderProblem("Periksa izin aplikasi pembaca CSV.")
    }
}

@Composable
private fun StorageOptions(state: ScreenState, actions: AppActions, storage: LocalStorage, status: StorageStatus) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<LedgerState.Ready?>(null, referentialEqualityPolicy()) }
    var rescue by remember { mutableStateOf<LedgerState.Ready?>(null, referentialEqualityPolicy()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun work(block: suspend () -> Unit) {
        working = true
        error = null
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: FolderProblem) { error = problem.message }
            catch (_: Exception) { error = "Gagal menyimpan. Periksa izin dan ruang kosong." }
            finally { working = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val request = waiting
        waiting = null
        if (tree != null) {
            if (request == null || request !== state.ready) error = "Pilih ulang folder."
            else work { storage.pick(tree, request) }
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val ready = rescue
        rescue = null
        if (uri != null) {
            if (ready == null || ready !== state.ready) error = "Pilih ulang lokasi salinan."
            else work { BackupFiles(context).saveBackup(uri, ready.snapshot) }
        }
    }
    fun pick() {
        error = null
        waiting = state.ready
        try { picker.launch(null) } catch (_: Exception) {
            waiting = null
            error = "Pemilih folder Android tidak tersedia."
        }
    }
    BackHandler(enabled = working) {}
    val tap = rememberTapSound()
    val choosingLocation = status.choosingLocation
    val mode = status.backupState(state.ready)
    val checking = mode == BackupState.Checking
    val busy = working || state.busy || waiting != null || rescue != null
    RestoreFlow(state.ready, actions, busy) { enabled, restoreButton ->
        val background = if (choosingLocation) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh
        Column(Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (choosingLocation) WelcomeSky()
            Column(Modifier.then(if (choosingLocation) Modifier.widthIn(max = 380.dp) else Modifier.statusBarsPadding())
                .fillMaxWidth().padding(horizontal = PageGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (choosingLocation) {
                    Text(if (status.restored) "Data dipulihkan" else "Selamat datang di Aureus", Modifier.fillMaxWidth().semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium, fontSize = 27.sp, textAlign = TextAlign.Center)
                    Text(if (status.restored) "Pilih folder asal atau folder kosong." else "Pilih folder untuk menyimpan data.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    PreferenceHeader("Penyimpanan lokal", { if (enabled) actions.back() })
                    BackupStatusPanel(state, status, mode)
                }
                if (working || checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { InlineError(it) }
                status.issue?.let { issue ->
                    InlineError(issue)
                    if (status.folder != null || choosingLocation) {
                        PrimaryButton("Coba lagi", { tap(); error = null; actions.retry() }, enabled = enabled)
                    }
                    FileButton("Simpan salinan", enabled) {
                        rescue = state.ready
                        try { saver.launch("Perubahan.aureus") } catch (_: Exception) {
                            rescue = null
                            error = "Pemilih berkas Android tidak tersedia."
                        }
                    }
                }
                if (status.folder == null) {
                    PrimaryButton("Pilih folder", { tap(); pick() }, enabled = enabled)
                } else {
                    FileButton("Lihat Transaksi.csv", enabled && mode == BackupState.Current) {
                        work { storage.openCsv(state.ready, context::viewCsv) }
                    }
                    FileButton("Ganti folder", enabled && !checking) { pick() }
                }
                Text(if (status.folder == null) "Pilih folder pribadi. Berkas tidak terenkripsi."
                    else "Berkas di folder ini tidak terenkripsi.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (choosingLocation) TextAlign.Center else TextAlign.Start)
                if (!status.restored) restoreButton()
                if (choosingLocation) {
                    MotionTextButton({ tap(); work { storage.device(state.ready) } }, Modifier.fillMaxWidth(),
                        enabled = enabled) { Text("Lanjut tanpa folder") }
                    Text(LOCAL_WARNING, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun WelcomeSky() {
    val top = (LocalConfiguration.current.screenHeightDp * .12f).coerceIn(40f, 135f).dp
    Column(Modifier.fillMaxWidth().skyBackground().statusBarsPadding().padding(top = top),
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
