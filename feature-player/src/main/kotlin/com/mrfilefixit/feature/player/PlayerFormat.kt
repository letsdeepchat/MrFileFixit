package com.mrfilefixit.feature.player

import java.util.Locale

/** 75_000 ms -> "1:15", 3_725_000 -> "1:02:05". Negative or unknown times read "0:00". */
internal fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) / MS_PER_SECOND)
    val hours = totalSeconds / SECONDS_PER_HOUR
    val minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

/** Playback speeds offered, 0.5x to 2x. */
internal val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

internal fun formatSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${String.format(Locale.ROOT, "%.2f", speed).trimEnd('0')}x"

/**
 * A horizontal drag over the video scrubs: the full width of the screen is [SCRUB_RANGE_MS] (90 s) at most, or the
 * whole file when it is shorter. Returns the position to seek to.
 */
internal fun scrubTarget(startMs: Long, dragFraction: Float, durationMs: Long): Long {
    val range = if (durationMs in 1 until SCRUB_RANGE_MS) durationMs else SCRUB_RANGE_MS
    val target = startMs + (dragFraction * range).toLong()
    return if (durationMs > 0) target.coerceIn(0, durationMs) else target.coerceAtLeast(0)
}

private const val MS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
internal const val SCRUB_RANGE_MS = 90_000L
