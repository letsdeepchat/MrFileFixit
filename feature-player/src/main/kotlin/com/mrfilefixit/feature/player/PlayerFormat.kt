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

/** Quick speed choices for music, 0.5x to 3x. */
internal val AUDIO_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

/** Quick speed choices for video, 0.25x to 4x. */
internal val VIDEO_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

internal const val MIN_SPEED = 0.25f
internal const val MAX_SPEED = 4f
internal const val MAX_AUDIO_SPEED = 3f
internal const val MIN_AUDIO_SPEED = 0.5f

/** Speeds outside 0.25x to 4x are clamped; the rest are rounded to 0.05x so labels stay short. */
internal fun clampSpeed(speed: Float): Float =
    (kotlin.math.round(speed.coerceIn(MIN_SPEED, MAX_SPEED) * SPEED_STEPS) / SPEED_STEPS)

/**
 * Where a relative seek of [deltaMs] from [positionMs] should land: never before 0, and never past the end when the
 * duration is known ([durationMs] <= 0 means unknown). Returns null when the file cannot seek at all, so the caller
 * does nothing instead of letting the player restart from 0 (what raw AAC did before constant-bitrate seeking).
 */
internal fun seekTarget(positionMs: Long, deltaMs: Long, durationMs: Long, seekable: Boolean): Long? {
    if (!seekable) return null
    val target = (positionMs.coerceAtLeast(0) + deltaMs).coerceAtLeast(0)
    return if (durationMs > 0) target.coerceAtMost(durationMs) else target
}

/** Seeks [deltaMs] from the current position with [seekTarget]; returns false when the file cannot seek. */
internal fun androidx.media3.common.Player.seekBy(deltaMs: Long): Boolean {
    val duration = duration.takeIf { it != androidx.media3.common.C.TIME_UNSET } ?: 0L
    val target = seekTarget(currentPosition, deltaMs, duration, isCurrentMediaItemSeekable) ?: return false
    seekTo(target)
    return true
}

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

private const val SPEED_STEPS = 20f
private const val MS_PER_SECOND = 1000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
internal const val SCRUB_RANGE_MS = 90_000L

/** The Media3 MIME type for a subtitle file by its extension, or null when the player cannot read it. */
internal fun subtitleMime(fileName: String): String? = when (fileName.substringAfterLast('.', "").lowercase()) {
    "srt" -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
    "vtt", "webvtt" -> androidx.media3.common.MimeTypes.TEXT_VTT
    "ass", "ssa" -> androidx.media3.common.MimeTypes.TEXT_SSA
    "ttml", "dfxp", "xml" -> androidx.media3.common.MimeTypes.APPLICATION_TTML
    else -> null
}

/** The name people know a subtitle type by ("SRT", "VTT", "ASS"), or null when it is not known. */
internal fun subtitleTypeName(mimeType: String?): String? = when (mimeType) {
    null -> null
    androidx.media3.common.MimeTypes.APPLICATION_SUBRIP -> "SRT"
    androidx.media3.common.MimeTypes.TEXT_VTT, androidx.media3.common.MimeTypes.APPLICATION_MP4VTT -> "VTT"
    androidx.media3.common.MimeTypes.TEXT_SSA -> "ASS"
    androidx.media3.common.MimeTypes.APPLICATION_TTML -> "TTML"
    androidx.media3.common.MimeTypes.APPLICATION_PGS -> "PGS"
    androidx.media3.common.MimeTypes.APPLICATION_VOBSUB -> "VobSub"
    androidx.media3.common.MimeTypes.APPLICATION_TX3G -> "TX3G"
    else -> null
}
