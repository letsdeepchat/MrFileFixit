package com.mrfilefixit.feature.player.trim

import java.util.Locale

/** 83_456 ms -> "01:23.456"; an hour and more reads "1:02:03.456". */
internal fun formatExact(ms: Long): String {
    val value = ms.coerceAtLeast(0)
    val hours = value / MS_PER_HOUR
    val rest = value % MS_PER_HOUR
    val tail = String.format(
        Locale.ROOT,
        "%02d:%02d.%03d",
        rest / MS_PER_MINUTE,
        rest % MS_PER_MINUTE / MS_PER_SECOND,
        rest % MS_PER_SECOND,
    )
    return if (hours > 0) "$hours:$tail" else tail
}

/** Reads what [formatExact] writes, and shorter forms ("83.4", "1:23"). Null when it is not a time. */
internal fun parseExact(text: String): Long? {
    val parts = text.trim().split(':')
    if (parts.size > MAX_PARTS) return null
    val seconds = parts.last().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 } ?: return null
    val higher = parts.dropLast(1).map { it.toLongOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    if (higher.isNotEmpty() && seconds >= SECONDS) return null
    val minutes = higher.fold(0L) { sum, n -> sum * SECONDS + n }
    return minutes * MS_PER_MINUTE + Math.round(seconds * MS_PER_SECOND)
}

/** The chosen part of a file. The ends never pass each other: [MIN_MS] stays between them, or all of a shorter file. */
internal data class TrimRange(val startMs: Long, val endMs: Long, val durationMs: Long) {
    val lengthMs: Long get() = endMs - startMs
    private val gap: Long get() = minOf(MIN_MS, durationMs)

    fun withStart(ms: Long): TrimRange = copy(startMs = ms.coerceIn(0, (endMs - gap).coerceAtLeast(0)))

    fun withEnd(ms: Long): TrimRange = copy(endMs = ms.coerceIn(minOf(startMs + gap, durationMs), durationMs))

    companion object {
        const val MIN_MS = 200L
    }
}

private const val MS_PER_SECOND = 1000L
private const val MS_PER_MINUTE = 60_000L
private const val MS_PER_HOUR = 3_600_000L
private const val SECONDS = 60
private const val MAX_PARTS = 3
