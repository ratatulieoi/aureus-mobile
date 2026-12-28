package com.aureus.moneytracking.ui.settings

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.storage.FolderProblem
import com.aureus.moneytracking.storage.LocalStorage
import com.aureus.moneytracking.storage.RestoreReview
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val CHANGED = "Data berubah. Pilih ulang berkas."

@Composable
internal fun BackupPage(state: LedgerState.Recovery, actions: AppActions, busy: Boolean) {
    val tap = rememberTapSound()
    RestoreFlow(state, actions, busy) { enabled, restoreButton ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = PageGutter, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader("Pulihkan data", showLogo = true)
            InlineError(state.message)
            SupportingText("Jangan hapus aplikasi atau datanya. Coba lagi sebelum memulihkan data.")
            PrimaryButton("Coba lagi", { tap(); actions.retry() }, enabled = enabled)
            restoreButton()
        }
    }
}

// The welcome, settings and recovery screens launch the same read-only document picker.
@Composable
internal fun RestoreFlow(
    state: LedgerState,
    actions: AppActions,
    busy: Boolean,
    content: @Composable (enabled: Boolean, restoreButton: @Composable () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val files = remember(context) { BackupFiles(context) }
    val storage = LocalStorage.get(context)
    val scope = rememberCoroutineScope()
    // A recreated picker may return without its original snapshot. Never substitute the new one.
    var importing by remember { mutableStateOf<LedgerState?>(null, referentialEqualityPolicy()) }
    var review by remember { mutableStateOf<RestoreReview?>(null) }
    var reading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enabled = !busy && !reading && importing == null
    fun read(block: suspend () -> RestoreReview) {
        reading = true
        error = null
        scope.launch {
            try {
                review = block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: FolderProblem) {
                error = problem.message
            } catch (_: Exception) {
                error = "Berkas tidak terbaca. Periksa lalu coba lagi."
            } finally {
                reading = false
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val expected = importing
        importing = null
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data
        when {
            expected == null -> error = "Proses terputus. Pilih ulang berkas."
            expected !== state -> error = CHANGED
            uri == null -> error = "Berkas tidak ditemukan. Pilih ulang berkas."
            else -> read { storage.reviewFile(uri, expected) }
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val expected = importing
        importing = null
        if (tree == null) return@rememberLauncherForActivityResult
        val current = review
        if (expected == null || expected !== state || current == null || !current.appliesTo(state)) {
            error = CHANGED
        } else {
            // Never leave a stale file available for confirmation after a failed folder check.
            review = null
            read { storage.checkFolder(tree, current) }
        }
    }
    val current = review
    if (current != null && current.appliesTo(state)) {
        PreviewPage(current, actions, !enabled, onCancel = { review = null }, checkFolder = {
            importing = state
            try {
                folder.launch(null)
            } catch (_: Exception) {
                importing = null
                review = null
                error = "Pemilih folder Android tidak tersedia."
            }
        })
        return
    }
    if (current != null) SideEffect {
        review = null
        error = CHANGED
    }
    BackHandler(enabled = reading) {}
    content(enabled) {
        if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { InlineError(it) }
        FileButton("Pulihkan data", enabled) {
            error = null
            importing = state
            try {
                importer.launch(files.importIntent())
            } catch (_: Exception) {
                importing = null
                error = "Pemilih berkas tidak tersedia."
            }
        }
    }
}

@Composable
internal fun FileButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val tap = rememberTapSound()
    OutlinedButton(onClick = { tap(); onClick() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source, enabled),
        enabled = enabled, interactionSource = source, shape = MaterialTheme.shapes.medium) {
        Text(label)
    }
}
