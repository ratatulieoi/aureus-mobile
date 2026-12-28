package com.aureus.moneytracking.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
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

internal enum class Cue(val resource: Int) {
    Tap(R.raw.bencho_wisp), Dock(R.raw.bencho_plop), Page(R.raw.bencho_glide), Back(R.raw.bencho_hush),
    Switch(R.raw.bencho_tick), Favorite(R.raw.bencho_glint), CheckIn(R.raw.bencho_glint),
    Transaction(R.raw.bencho_paid), Save(R.raw.bencho_perk), Remove(R.raw.bencho_toss),
}

internal class Feedback(val message: String, val cue: Cue, val detail: String? = null)

internal fun feedback(before: LedgerSnapshot?, after: LedgerSnapshot, message: String, transactionSave: Boolean): Feedback {
    val added = before != null && after.transactions.size > before.transactions.size
    val row = if (added) after.transactions.take(after.transactions.size - before.transactions.size)
        .firstOrNull { it.recordedOn != null } else null
    val cue = when {
        transactionSave || row != null -> Cue.Transaction
        message.endsWith("dihapus") -> Cue.Remove
        before != null && after.checkIns.size > before.checkIns.size -> Cue.CheckIn
        before != null && after.templates.size > before.templates.size -> Cue.Favorite
        before != null && after.templates.size < before.templates.size -> Cue.Tap
        before != null && (before.soundEnabled != after.soundEnabled || before.dailyReminder != after.dailyReminder ||
            before.notificationPreferences.enabled != after.notificationPreferences.enabled) -> Cue.Switch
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
        val samples = Cue.entries.map { it.resource }.distinct().associateWith { resource ->
            pool.load(context, resource, 1).also { id -> if (id != 0) loaded[id] = CompletableDeferred() }
        }
        ids = Cue.entries.associateWith { samples.getValue(it.resource) }
    }
    private var last = 0L
    private var lastPayment = 0L
    private var lastTap = 0L

    fun tap(cue: Cue, state: StateFlow<ShellState>) {
        if ((state.value.frame.ledger as? LedgerState.Ready)?.snapshot?.soundEnabled != true) return
        val now = SystemClock.elapsedRealtime()
        val id = ids.getValue(cue)
        if (now - lastTap < 50 || loaded[id]?.isCompleted != true) return
        // Don't queue delayed clicks or let a tap displace a confirmation or navigation sound.
        if (pool.play(id, 1f, 1f, 0, 0, 1f) != 0) lastTap = now
    }

    suspend fun play(cue: Cue, state: StateFlow<ShellState>) {
        val id = ids.getValue(cue)
        if (withTimeoutOrNull(500) { loaded[id]?.await() } != true) return
        if ((state.value.frame.ledger as? LedgerState.Ready)?.snapshot?.soundEnabled != true) return
        val now = SystemClock.elapsedRealtime()
        if (cue == Cue.Transaction && now - lastPayment < 480) return
        if ((cue == Cue.Page || cue == Cue.Back || cue == Cue.Switch) && now - last < 130) return
        if (pool.play(id, 1f, 1f, 1, 0, 1f) != 0) {
            if (cue == Cue.Transaction) lastPayment = now
            last = now
        }
    }
    fun release() = pool.release()
}

// Keep the original anchor through dismissal, even when navigation changes.
private class Confirmation(val item: Feedback, route: Navigation?) {
    val screenKey = route?.screenKey
    val atTop = route?.current?.entry != null
    val bottom = if (route?.current == null) 88.dp else 18.dp
    var visible by mutableStateOf(true)
}

@Composable
internal fun BoxScope.FeedbackHost(events: Flow<Feedback>, state: StateFlow<ShellState>, shell: ShellState) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sounds = remember(context) { Sounds(context) }
    val tap = LocalTapSound.current
    DisposableEffect(sounds) { onDispose { sounds.release() } }
    DisposableEffect(tap, sounds, state, lifecycle) {
        fun click(cue: Cue) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) sounds.tap(cue, state)
        }
        tap?.play = { click(Cue.Tap) }
        tap?.switch = { click(Cue.Switch) }
        onDispose { tap?.play = null; tap?.switch = null }
    }
    var confirmation by remember { mutableStateOf<Confirmation?>(null) }
    LaunchedEffect(events, lifecycle, sounds, state) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                events.collectLatest { next ->
                    if (next.message.isNotEmpty()) confirmation = Confirmation(next, state.value.navigation)
                    sounds.play(next.cue, state)
                }
            } finally { confirmation = null }
        }
    }
    // Sound-only events must not cancel the message timeout or restart the animation.
    val notice = confirmation
    val accessibility = LocalAccessibilityManager.current
    if (notice != null && notice.visible) {
        LaunchedEffect(notice, shell.navigation?.screenKey) {
            if (notice.screenKey == state.value.navigation?.screenKey) {
                val timeout = if (notice.item.detail != null || notice.item.message.length > 30) 3400L else 2200L
                delay(accessibility?.calculateRecommendedTimeoutMillis(
                    timeout, containsIcons = true, containsText = true, containsControls = true,
                ) ?: timeout)
            }
            notice.visible = false
        }
    }
    NoticeVisibility(
        visible = notice?.visible == true,
        atTop = notice?.atTop == true,
        modifier = Modifier.safeDrawingPadding().padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = notice?.bottom ?: 0.dp),
    ) {
        if (notice != null) {
            val item = notice.item
            val (icon, color) = when (item.cue) {
                Cue.Remove -> Icons.Rounded.DeleteOutline to Color(0xFFFFDDCC)
                Cue.Favorite -> Icons.Rounded.Star to Color(0xFFFFE6A6)
                else -> Icons.Rounded.Check to Color(0xFFA0EDCB)
            }
            val shape = RoundedCornerShape(21.dp)
            val rim = if (isNight) MaterialTheme.colorScheme.outline else Ink
            Row(Modifier.background(rim, shape).padding(bottom = 3.dp)
                .background(MaterialTheme.colorScheme.surface, shape).border(1.5.dp, rim, shape)
                .padding(start = 10.dp, end = 3.dp, top = 4.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(icon, null, Modifier.background(color, CircleShape).size(34.dp).padding(6.dp), tint = Ink)
                val scroll = key(item) { rememberScrollState() }
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                    Text(item.message, style = MaterialTheme.typography.titleSmall)
                    item.detail?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium) }
                }
                MotionIconButton(onClick = { notice.visible = false }, tapSound = true) {
                    Icon(Icons.Rounded.Close, "Tutup notifikasi", Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.NoticeVisibility(
    visible: Boolean, atTop: Boolean, modifier: Modifier, content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val motion = motionEnabled()
    val direction = if (atTop) -1 else 1
    // Animate one content-sized card around its center, never the width of the host.
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.align(if (atTop) Alignment.TopCenter else Alignment.BottomCenter).widthIn(max = 320.dp),
        enter = if (motion) fadeIn(tween(140)) +
            slideInVertically(spring(.77f, 420f)) { direction * it / 3 } +
            scaleIn(spring(.72f, 400f), initialScale = .92f) else EnterTransition.None,
        exit = if (motion) fadeOut(tween(150)) +
            slideOutVertically(tween(170)) { direction * it / 5 } else ExitTransition.None,
        label = "Notifikasi", content = content,
    )
}

@Composable
internal fun BoxScope.PromptCard(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    NoticeVisibility(visible, atTop = true, modifier = Modifier.safeDrawingPadding().padding(16.dp)) {
        val shape = RoundedCornerShape(21.dp)
        val rim = if (isNight) MaterialTheme.colorScheme.outline else Ink
        Surface(Modifier.width(IntrinsicSize.Max).background(rim, shape).padding(bottom = 3.dp)
            .border(1.5.dp, rim, shape), shape = shape) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), content = content)
        }
    }
}
