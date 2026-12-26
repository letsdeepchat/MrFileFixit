package com.mrfilefixit.feature.image.ui

import com.mrfilefixit.core.domain.exam.DocumentKind
import com.mrfilefixit.core.domain.exam.DocumentSpec
import com.mrfilefixit.core.domain.exam.ExamProfile
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A one-tap size for Resize. Exam presets carry the exam's [spec], so the output is also cropped to the
 * exact pixels and compressed into the exam's KB window; the passport preset only sets pixels.
 */
data class ResizePreset(
    val id: String,
    val width: Int,
    val height: Int,
    /** Exam short name, e.g. "SSC CGL"; null for the generic passport preset. */
    val examName: String? = null,
    val spec: DocumentSpec? = null,
) {
    companion object {
        /** 35 x 45 mm at 300 dpi, the common Indian passport photo size. */
        val PASSPORT = ResizePreset("passport", width = 413, height = 531)

        fun fromExam(profile: ExamProfile, spec: DocumentSpec) = ResizePreset(
            id = "${profile.id}:${spec.kind.name}",
            width = spec.targetWidth,
            height = spec.targetHeight,
            examName = profile.shortName,
            spec = spec,
        )
    }
}

/**
 * Presets offered on the Resize tab: the linked exam's uploads first (when the user came from an exam),
 * then the passport size and a few common exam uploads.
 */
internal object ResizePresets {
    private val defaults = listOf(
        "ssc-cgl" to DocumentKind.PHOTO,
        "upsc-cse" to DocumentKind.SIGNATURE,
        "ibps-po" to DocumentKind.PHOTO,
    )

    fun build(profiles: List<ExamProfile>, linkedExamId: String?): List<ResizePreset> {
        val linked = profiles.firstOrNull { it.id == linkedExamId }
            ?.let { profile -> profile.documents.map { ResizePreset.fromExam(profile, it) } }
            .orEmpty()
        val common = defaults.mapNotNull { (id, kind) ->
            profiles.firstOrNull { it.id == id }?.let { profile ->
                profile.document(kind)?.let { ResizePreset.fromExam(profile, it) }
            }
        }
        return (linked + ResizePreset.PASSPORT + common).distinctBy { it.id }
    }
}

/** Keeps width and height in the source image's ratio while the user types either one. */
internal object AspectRatioSync {
    fun heightFor(width: Int, sourceWidth: Int, sourceHeight: Int): Int =
        (width.toLong() * sourceHeight / sourceWidth.toDouble()).roundToInt().coerceAtLeast(1)

    fun widthFor(height: Int, sourceWidth: Int, sourceHeight: Int): Int =
        (height.toLong() * sourceWidth / sourceHeight.toDouble()).roundToInt().coerceAtLeast(1)
}

/** Why a typed Resize width or height cannot be used; shown under the field. */
enum class ResizeSizeError { EMPTY, TOO_SMALL, TOO_LARGE, TOO_MANY_PIXELS }

/**
 * Safe bounds for a custom Resize size. A side of 0 has no image, and a huge box (the fields take up to five digits)
 * would need a bitmap of gigabytes and run out of memory, so each side is kept to [MAX_SIDE] px and the whole box to
 * [MAX_PIXELS] (a 160 MB bitmap at most, which mid-range phones can still allocate).
 */
internal object ResizeBounds {
    const val MIN_SIDE = 1
    const val MAX_SIDE = 8_000
    const val MAX_PIXELS = 40_000_000L

    /** Whole megapixels in [MAX_PIXELS], for the error message. */
    const val MAX_MEGAPIXELS = (MAX_PIXELS / 1_000_000L).toInt()

    /** The problem with one side typed as [text], or null when it is usable. */
    fun sideError(text: String): ResizeSizeError? {
        val value = text.toIntOrNull()
            ?: return if (text.isBlank()) ResizeSizeError.EMPTY else ResizeSizeError.TOO_LARGE
        return when {
            value < MIN_SIDE -> ResizeSizeError.TOO_SMALL
            value > MAX_SIDE -> ResizeSizeError.TOO_LARGE
            else -> null
        }
    }

    /** [width] x [height] scaled down, keeping its shape, until it fits every bound (a photo's own size, say). */
    fun fit(width: Int, height: Int): Pair<Int, Int> {
        val w = width.coerceAtLeast(MIN_SIDE)
        val h = height.coerceAtLeast(MIN_SIDE)
        val scale = minOf(
            1.0,
            MAX_SIDE.toDouble() / maxOf(w, h),
            sqrt(MAX_PIXELS.toDouble() / (w.toLong() * h)),
        )
        return (w * scale).toInt().coerceAtLeast(MIN_SIDE) to (h * scale).toInt().coerceAtLeast(MIN_SIDE)
    }

    /** Errors for (width, height). Two usable sides that make too large a box flag the height, next to the cause. */
    fun errors(width: String, height: String): Pair<ResizeSizeError?, ResizeSizeError?> {
        val widthError = sideError(width)
        val heightError = sideError(height)
        if (widthError != null || heightError != null) return widthError to heightError
        val pixels = width.toLong() * height.toLong()
        return null to ResizeSizeError.TOO_MANY_PIXELS.takeIf { pixels > MAX_PIXELS }
    }
}
