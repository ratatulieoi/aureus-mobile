package com.aureus.moneytracking.ui.updates

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.update.UpdatePhase
import com.aureus.moneytracking.update.UpdateState

private val steps = listOf("Unduh", "Verifikasi", "Siap dipasang")

@Composable
internal fun UpdateSteps(state: UpdateState) {
    val release = state.available ?: return
    val ready = when (state.phase) {
        UpdatePhase.READY, UpdatePhase.SETTINGS, UpdatePhase.INSTALLING -> true
        UpdatePhase.AVAILABLE, UpdatePhase.METERED, UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING -> false
        // An error can happen in the installer, not just while fetching or checking the file.
        // Show the updater's error rather than guessing a failed step from a byte count.
        else -> return
    }
    // A cached APK can go straight to verification without downloading any new bytes.
    val downloaded = if (ready) 1f else updateProgress(state.downloadedBytes, release.sizeBytes) ?: 0f
    val colors = MaterialTheme.colorScheme
    val motion = motionEnabled()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, label ->
            val active = when (index) {
                0 -> state.phase == UpdatePhase.DOWNLOADING
                1 -> state.phase == UpdatePhase.VERIFYING
                else -> false
            }
            val target = if (index == 0) downloaded else if (ready) 1f else 0f
            val fill = if (motion) animateFloatAsState(target, tween(150), label = label).value else target
            val color = when {
                target == 1f -> colors.tertiary
                active -> colors.primary
                else -> colors.onSurfaceVariant
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
                if (active && index == 0 && release.sizeBytes > 0) {
                    progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f)
                }
                stateDescription = when {
                    target == 1f -> "Selesai"
                    active -> "Sedang berlangsung"
                    else -> "Menunggu"
                }
            }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                    .background(if (active) colors.primaryContainer else colors.surfaceVariant)) {
                    Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(color, CircleShape))
                }
                Text(label, style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
    }
}
