package com.aureus.moneytracking.ui.settings

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class RestoreReview(val preview: BackupPreview, val expected: LedgerState) {
    fun appliesTo(current: LedgerState) = current === expected
}

private const val CHANGED = "Data berubah. Pilih kembali berkas cadangan untuk memeriksanya."
private const val INTERRUPTED = "Proses terputus. Ulangi pemilihan berkas."
private const val PICKER_ERROR = "Pemilih berkas tidak bisa dibuka. Periksa aplikasi berkas di perangkat ini."
private const val INVALID_BACKUP = "Cadangan tidak valid. Pilih Data.aureus yang utuh, maksimal 16 MiB. Data belum diubah."

@Composable
internal fun BackupPage(state: LedgerState, actions: AppActions, busy: Boolean, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val tap = rememberTapSound()
    val files = remember(context) { BackupFiles(context) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // A recreated picker may return without its original snapshot. Never substitute the new one.
    var importing by remember { mutableStateOf<LedgerState?>(null, referentialEqualityPolicy()) }
    var review by remember { mutableStateOf<RestoreReview?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val enabled = !busy && !working && importing == null

    fun runFile(failure: String, block: suspend () -> Unit) {
        if (working) return
        error = null
        working = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                error = "Akses berkas ditolak. Pilih berkas atau lokasi lain."
            } catch (_: Exception) {
                error = failure
            } catch (_: OutOfMemoryError) {
                error = "Memori tidak cukup untuk memproses berkas. Tutup aplikasi lain lalu coba lagi."
            } finally {
                working = false
            }
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val expected = importing
        importing = null
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data
        when {
            expected == null -> error = INTERRUPTED
            expected !== state -> error = CHANGED
            uri == null -> error = "Berkas tidak ditemukan. Pilih kembali cadangan Anda."
            else -> runFile("Cadangan tidak bisa dibaca. Periksa berkas lalu coba lagi.") {
                try {
                    val text = files.read(uri)
                    val preview = withContext(Dispatchers.Default) { BackupCodec.decode(text) }
                    review = RestoreReview(preview, expected)
                } catch (_: BackupValidationException) {
                    error = INVALID_BACKUP
                }
            }
        }
    }
    val current = review
    if (current != null && current.appliesTo(state)) {
        PreviewPage(current, actions, busy, onCancel = { review = null })
        return
    }
    if (current != null) {
        SideEffect {
            review = null
            error = CHANGED
        }
    }
    BackHandler(enabled = onBack != null || working) { if (!working) onBack?.invoke() }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 8.dp)) {
                Column(Modifier.weight(1f).heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                    error?.let { InlineError(it) }
                }
                MotionIconButton(onClick = { tap(); error = null }) { Icon(Icons.Outlined.Close, "Tutup pesan") }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            state = list,
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state is LedgerState.Ready) {
                item {
                    ScreenHeader("Pemulihan data", onBack = { if (!working && onBack != null) { tap(); onBack() } })
                    SectionLabel("Data saat ini", Modifier.padding(top = 20.dp, bottom = 8.dp))
                    SnapshotSummary(state.snapshot)
                }
                item { SupportingText("Setelah pemulihan, pilih kembali folder penyimpanan. Aureus tidak menimpa data di folder.") }
            } else if (state is LedgerState.Recovery) {
                gate(state, actions, enabled)
            }
            item {
                SectionLabel("Pulihkan dari cadangan", Modifier.padding(top = 12.dp, bottom = 8.dp))
                SupportingText("Pilih Data.aureus. Periksa isinya sebelum mengganti semua data.")
            }
            item {
                FileButton("Pilih berkas cadangan", enabled) {
                    review = null
                    error = null
                    importing = state
                    try {
                        importer.launch(files.importIntent())
                    } catch (_: Exception) {
                        importing = null
                        error = PICKER_ERROR
                    }
                }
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
