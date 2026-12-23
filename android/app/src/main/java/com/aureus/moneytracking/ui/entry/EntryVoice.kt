package com.aureus.moneytracking.ui.entry

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aureus.moneytracking.contract.VoiceFields
import com.aureus.moneytracking.domain.VoiceParser
import com.aureus.moneytracking.platform.AndroidVoiceInput
import com.aureus.moneytracking.platform.AndroidVoiceInput.Event
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.MotionTextButton
import com.aureus.moneytracking.ui.design.RollingText
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.ui.design.rememberTapSound
import com.aureus.moneytracking.ui.design.rupiah
import com.aureus.moneytracking.ui.design.selectionColor

private sealed class Stage(val label: String) {
    data object Permission : Stage("Menunggu izin mikrofon")
    data object Starting : Stage("Menyiapkan mikrofon…")
    class Listening : Stage("Sedang mendengarkan…") {
        val levels = VoiceLevels()
    }
    data object Processing : Stage("Memproses suara…")
}

internal class EntryVoice(
    val active: Boolean,
    val canStart: Boolean,
    val listening: Boolean,
    val levels: VoiceLevels?,
    val message: String?,
    val error: String?,
    val start: () -> Unit,
    val stop: () -> Unit,
    val cancel: () -> Unit,
    val openSettings: (() -> Unit)?,
)

@Composable
internal fun rememberEntryVoice(
    state: ScreenState,
    startOnOpen: Boolean,
    onStart: () -> Unit,
    onFields: (VoiceFields) -> Unit,
): EntryVoice {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val input = remember(lifecycle) { AndroidVoiceInput(context) }
    val generation = remember { state.ready.generation }
    val current by rememberUpdatedState(state)
    val applyFields by rememberUpdatedState(onFields)
    val motion by rememberUpdatedState(motionEnabled())
    var stage by remember { mutableStateOf<Stage?>(null) }
    var partial by remember { mutableStateOf<VoiceFields?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var consumed by rememberSaveable { mutableStateOf(false) }
    // Keep the launcher occupied until its result arrives, but never restore permission to start a session.
    var outstanding by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<AndroidVoiceInput, String>?>(null) }

    fun available() = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
        current.ready.generation == generation && !current.busy

    fun cancel() {
        pending = null
        stage = null
        partial = null
        message = null
        error = null
        permissionDenied = false
        input.cancel()
    }

    fun listen() {
        stage = Stage.Starting
        input.start { event ->
            if (stage == null || !available()) {
                cancel()
                return@start
            }
            when (event) {
                Event.Listening -> if (stage !is Stage.Listening) stage = Stage.Listening()
                is Event.Level -> if (motion) (stage as? Stage.Listening)?.levels?.add(event.rmsdB)
                Event.Processing -> stage = Stage.Processing
                is Event.Transcript -> {
                    val fields = VoiceParser.parse(event.text, current.now, current.zone)
                    if (event.isFinal) {
                        stage = null
                        partial = null
                        applyFields(fields)
                        error = fields.warning
                        message = if (error == null) "Selesai. Periksa nominal dan catatan." else "Selesai mendengarkan."
                    } else partial = fields
                }
                is Event.Error -> {
                    stage = null
                    partial?.let { applyFields(it) }
                    partial = null
                    error = event.message
                }
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val request = pending
        pending = null
        outstanding = false
        if (request != null && request.first === input && request.second == generation && stage == Stage.Permission) {
            stage = null
            if (available()) {
                if (granted) listen() else {
                    permissionDenied = true
                    error = "Mikrofon belum diizinkan. Kamu tetap bisa mengetik."
                }
            }
        }
    }

    fun start() {
        if (!available() || stage != null || outstanding) return
        cancel()
        onStart()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            listen()
        } else {
            pending = input to generation
            outstanding = true
            stage = Stage.Permission
            try {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: RuntimeException) {
                outstanding = false
                cancel()
                error = "Izin mikrofon tidak dapat diminta. Silakan ketik secara manual."
            }
        }
    }

    DisposableEffect(input, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || (event == Lifecycle.Event.ON_PAUSE && stage != Stage.Permission)) {
                if (stage != null) cancel()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            cancel()
            input.close()
        }
    }
    LaunchedEffect(Unit) {
        if (startOnOpen && !consumed) {
            consumed = true
            start()
        }
    }
    val preview = partial?.let { listOfNotNull(it.amount?.let { value -> rupiah(value) }, it.description).joinToString(" · ") }
    val listening = stage as? Stage.Listening
    return EntryVoice(
        active = stage != null,
        canStart = !outstanding && stage == null && !state.busy,
        listening = listening != null,
        levels = if (motion) listening?.levels else null,
        message = stage?.let { listOfNotNull(it.label, preview).joinToString("\n") } ?: message,
        error = error,
        start = ::start,
        stop = input::stop,
        cancel = ::cancel,
        openSettings = if (permissionDenied && !state.busy) ({
            val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            try {
                context.startActivity(details)
            } catch (_: RuntimeException) {
                error = "Setelan aplikasi tidak dapat dibuka. Kamu tetap bisa mengetik."
            }
        }) else null,
    )
}

// Each listening stage owns its own display history. No audio buffers are requested or retained.
internal class VoiceLevels {
    private val bars = FloatArray(16)
    private var count by mutableIntStateOf(0)
    private val hasSamples by derivedStateOf { count > 0 }

    fun add(rmsdB: Float) {
        // Recognizers do not share a calibrated scale. Clamp typical speech levels for display.
        bars[count % bars.size] = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        count++
    }

    @Composable
    fun Waveform() {
        // Some services never send RMS. After the first sample, only the draw pass updates.
        if (!hasSamples) return
        val ink = MaterialTheme.colorScheme.error
        Canvas(Modifier.padding(top = 4.dp).size(80.dp, 16.dp).graphicsLayer()) {
            val end = count
            val step = size.width / bars.size
            val stroke = step * .56f
            for (age in 0 until minOf(end, bars.size)) {
                val level = bars[(end - 1 - age) % bars.size]
                val half = (size.height - stroke) * level / 2f
                val x = size.width - (age + .5f) * step
                drawLine(ink, Offset(x, center.y - half), Offset(x, center.y + half), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun VoiceStatus(voice: EntryVoice) {
    Column(Modifier.fillMaxWidth()) {
        voice.message?.let { message ->
            val colors = MaterialTheme.colorScheme
            val background = when {
                voice.listening -> Color(0xFFFFF3CE)
                !voice.active && voice.error == null -> colors.tertiaryContainer
                else -> colors.secondaryContainer
            }
            Row(
                Modifier.fillMaxWidth().revealPanel().background(selectionColor(background), RoundedCornerShape(16.dp))
                    .padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!voice.active && voice.error == null) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), tint = colors.tertiary)
                }
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    RollingText(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
                    voice.levels?.Waveform()
                }
                if (voice.active) {
                    val tap = rememberTapSound()
                    MotionTextButton(onClick = { tap(); voice.cancel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Batal") }
                }
            }
        }
        voice.error?.let { InlineError(it, onRetry = voice.start.takeIf { voice.canStart }) }
        voice.openSettings?.let { openSettings ->
            MotionTextButton(onClick = openSettings, modifier = Modifier.heightIn(min = 48.dp), tapSound = true) { Text("Buka setelan") }
        }
    }
}
