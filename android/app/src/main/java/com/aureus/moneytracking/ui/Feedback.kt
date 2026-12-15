package com.aureus.moneytracking.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.platform.hasActivity
import com.aureus.moneytracking.ui.design.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDateTime

internal enum class Cue(val resource: Int) {
    Record(R.raw.cue_record), Page(R.raw.cue_page), Back(R.raw.cue_back), Remove(R.raw.cue_remove),
    Favorite(R.raw.cue_favorite), CheckIn(R.raw.cue_checkin), Save(R.raw.cue_save), Switch(R.raw.cue_switch),
}

internal class Feedback(val message: String, val cue: Cue, val detail: String? = null)

internal fun feedback(before: LedgerSnapshot?, after: LedgerSnapshot, message: String): Feedback {
    val added = before != null && after.transactions.size > before.transactions.size
    val row = if (added) after.transactions.take(after.transactions.size - before.transactions.size)
        .firstOrNull { it.recordedOn != null } else null
    val cue = when {
        row != null || (added && message == "Transaksi disimpan") -> Cue.Record
        before != null && before.checkIns != after.checkIns -> Cue.CheckIn
        before != null && before.templates != after.templates -> Cue.Favorite
        before != null && !before.soundEnabled && after.soundEnabled -> Cue.Record
        message.endsWith("dihapus") -> Cue.Remove
        else -> Cue.Save
    }
    val day = row?.recordedOn
    val streak = if (day == null || before?.hasActivity(day) == true) 0 else {
        val days = after.transactions.mapNotNullTo(mutableSetOf()) { it.recordedOn } + after.checkIns
        var count = 0
        while (day.minusDays(count.toLong()) in days) count++
        count
    }
    return Feedback(message, cue, if (streak > 1) "$streak hari beruntun" else null)
}

private class Sounds(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val loaded = mutableMapOf<Int, CompletableDeferred<Boolean>>()
    private val ids: Map<Cue, Int>

    init {
        // SoundPool posts completion to the main looper. Install the listener before loading any sample.
        pool.setOnLoadCompleteListener { _, id, status -> loaded[id]?.complete(status == 0) }
        ids = Cue.entries.associateWith { cue ->
            pool.load(context, cue.resource, 1).also { id -> if (id != 0) loaded[id] = CompletableDeferred() }
        }
    }
    private var last = 0L
    private var recorded = 0L
    suspend fun play(cue: Cue, state: StateFlow<ShellState>) {
        val id = ids.getValue(cue)
        if (withTimeoutOrNull(500) { loaded[id]?.await() } != true) return
        if ((state.value.frame.ledger as? LedgerState.Ready)?.snapshot?.soundEnabled != true) return
        val now = SystemClock.elapsedRealtime()
        if (cue == Cue.Record && now - recorded < 480) return
        if ((cue == Cue.Page || cue == Cue.Back || cue == Cue.Switch) && now - last < 130) return
        if (pool.play(id, 1f, 1f, 1, 0, 1f) != 0) {
            if (cue == Cue.Record) recorded = now
            last = now
        }
    }
    fun release() = pool.release()
}

@Composable
internal fun BoxScope.FeedbackHost(events: Flow<Feedback>, state: StateFlow<ShellState>, shell: ShellState) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sounds = remember(context) { Sounds(context) }
    DisposableEffect(sounds) { onDispose { sounds.release() } }
    var event by remember { mutableStateOf<Feedback?>(null) }
    LaunchedEffect(events, lifecycle, sounds, state) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                events.collectLatest { next ->
                    event = next.takeIf { it.message.isNotEmpty() }
                    sounds.play(next.cue, state)
                    delay(if (next.detail != null || next.message.length > 30) 3400 else 2200)
                    event = null
                }
            } finally { event = null }
        }
    }
    val entry = shell.navigation?.current?.entry != null
    AnimatedContent(event, modifier = Modifier.align(if (entry) Alignment.TopCenter else Alignment.BottomCenter)
        .safeDrawingPadding().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = if (shell.navigation?.current == null) 88.dp else 18.dp),
        transitionSpec = {
            val direction = if (entry) -1 else 1
            (fadeIn(tween(150)) + slideInVertically(tween(270)) { direction * it / 3 } + scaleIn(initialScale = .94f)) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(180)) { direction * it / 4 }) using null
        }, label = "Notifikasi") { item ->
        if (item != null) {
            val (icon, color) = when (item.cue) {
                Cue.Remove -> Icons.Rounded.DeleteOutline to Color(0xFFFFDDCC)
                Cue.Favorite -> Icons.Rounded.Star to Color(0xFFFFE6A6)
                else -> Icons.Rounded.Check to Color(0xFFA0EDCB)
            }
            val shape = RoundedCornerShape(21.dp)
            Row(Modifier.widthIn(max = 370.dp).background(Ink, shape).padding(bottom = 3.dp)
                .background(MaterialTheme.colorScheme.surface, shape).border(1.5.dp, Ink, shape)
                .padding(start = 10.dp, end = 3.dp, top = 4.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(icon, null, Modifier.background(color, CircleShape).size(34.dp).padding(6.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(item.message, style = MaterialTheme.typography.titleSmall)
                    item.detail?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium) }
                }
                IconButton(onClick = { event = null }) { Icon(Icons.Rounded.Close, "Tutup notifikasi", Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
internal fun BoxScope.DailyPrompt(state: ScreenState, actions: AppActions) {
    val today = state.today
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("daily", Context.MODE_PRIVATE) }
    val key = "${state.ready.generation}:$today"
    var dismissed by rememberSaveable(key) { mutableStateOf(prefs.getString("dismissed", null) == key) }
    fun dismiss() {
        dismissed = true
        prefs.edit().putString("dismissed", key).apply()
    }
    var due by remember(today) { mutableStateOf(false) }
    LaunchedEffect(today, state.now) {
        val at = today.atTime(20, 0).atZone(state.zone).toInstant().toEpochMilli()
        delay((at - System.currentTimeMillis()).coerceAtLeast(0))
        due = LocalDateTime.now(state.zone).hour >= 20
    }
    AnimatedVisibility(due && !dismissed && state.snapshot.dailyReminder && !state.snapshot.hasActivity(today),
        Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(12.dp),
        enter = fadeIn() + slideInVertically { -it / 3 }, exit = fadeOut() + slideOutVertically { -it / 3 }) {
        val shape = RoundedCornerShape(21.dp)
        Column(Modifier.widthIn(max = 370.dp).background(Ink, shape).padding(bottom = 3.dp)
            .background(MaterialTheme.colorScheme.surface, shape).border(1.5.dp, Ink, shape).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Notifications, null, Modifier.background(Color(0xFFFFDF89), CircleShape).size(36.dp).padding(7.dp))
                Text("Waktunya mencatat", Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = ::dismiss) { Icon(Icons.Rounded.Close, "Tutup pengingat") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { actions.write("Hari ini ditandai") { setCheckIn(today, true, it) } },
                    enabled = !state.busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) { Text("Tidak ada transaksi") }
                Button(onClick = { dismiss(); actions.entry(EntryRequest.New()) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(6.dp)) { Text("Catat sekarang") }
            }
        }
    }
}
