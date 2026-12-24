package com.renderleaf.leafcaption.domain

import java.util.Locale

object TimingUtils {
    fun formatTimestampMs(timeMs: Long): String {
        val safeMs = timeMs.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val tenths = (safeMs % 1000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    fun formatDurationMs(durationMs: Long): String {
        val safeMs = durationMs.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun normalizeWordTiming(startMs: Long, endMs: Long, minDurationMs: Long = 50L): Pair<Long, Long> {
        val clampedStart = startMs.coerceAtLeast(0L)
        val clampedEnd = endMs.coerceAtLeast(clampedStart + minDurationMs)
        return clampedStart to clampedEnd
    }
}
