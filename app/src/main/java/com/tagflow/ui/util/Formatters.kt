package com.tagflow.ui.util

import java.util.Locale

fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "--:--"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val megabytes = bytes / (1024.0 * 1024.0)
    if (megabytes >= 1024.0) {
        return String.format(Locale.getDefault(), "%.1f GB", megabytes / 1024.0)
    }
    return String.format(Locale.getDefault(), "%.1f MB", megabytes)
}

fun formatNumber(value: Int): String = String.format(Locale.getDefault(), "%,d", value)
