package com.aureus.moneytracking.ui.updates

import com.aureus.moneytracking.update.UpdatePhase
import java.text.NumberFormat
import java.util.Locale

internal fun updateSize(bytes: Long): String {
    if (bytes < 0) return "Ukuran belum tersedia"
    val divisor = when {
        bytes >= 1_000_000_000 -> 1_000_000_000L
        bytes >= 1_000_000 -> 1_000_000L
        bytes >= 1_000 -> 1_000L
        else -> 1L
    }
    val unit = when (divisor) {
        1_000_000_000L -> "GB"
        1_000_000L -> "MB"
        1_000L -> "KB"
        else -> "B"
    }
    val number = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 1
    }.format(bytes.toDouble() / divisor)
    return "$number $unit"
}

internal fun updateProgress(downloaded: Long, total: Long): Float? =
    if (total <= 0) null else (downloaded.toDouble() / total).coerceIn(0.0, 1.0).toFloat()

internal fun updatePhaseLabel(phase: UpdatePhase): String = when (phase) {
    UpdatePhase.IDLE -> "Belum memeriksa pembaruan"
    UpdatePhase.CHECKING -> "Memeriksa pembaruan"
    UpdatePhase.CURRENT -> "Tidak ada pembaruan baru"
    UpdatePhase.AVAILABLE -> "Pembaruan tersedia"
    UpdatePhase.METERED -> "Unduhan menunggu persetujuan"
    UpdatePhase.DOWNLOADING -> "Mengunduh pembaruan"
    UpdatePhase.VERIFYING -> "Memeriksa berkas unduhan"
    UpdatePhase.READY -> "Pembaruan siap dipasang"
    UpdatePhase.SETTINGS -> "Menunggu izin pemasangan Android"
    UpdatePhase.INSTALLING -> "Menunggu konfirmasi pemasangan Android"
    UpdatePhase.ERROR -> "Pembaruan belum selesai"
}
