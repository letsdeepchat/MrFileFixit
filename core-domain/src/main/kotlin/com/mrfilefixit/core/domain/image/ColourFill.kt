@file:Suppress("MagicNumber") // Hash constants of the grain noise.

package com.mrfilefixit.core.domain.image

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * "Erase object" with a picked colour: the eyedropper's sampling ([sample]) and the painting of colour strokes
 * ([paint]). Pure code on packed ARGB pixels, so the same maths runs on the preview and on the full-size photo:
 * strokes are stored normalised to the picture and their radius as a share of its shorter side (the same rule as
 * [ObjectErase.rasterize]), so they land on the same spot at any resolution.
 */
object ColourFill {
    /** The eyedropper reads a (2 x radius + 1)² patch: 5 x 5 pixels by default. */
    const val SAMPLE_RADIUS = 2
    private const val TRIM_SHARE = 0.2f
    private const val MIN_TRIMMED = 5
    private const val CHANNEL = 255f
    private const val BYTE = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val ALPHA_MASK = -0x1000000
    private const val LUMA_R = 0.299f
    private const val LUMA_G = 0.587f
    private const val LUMA_B = 0.114f
    private const val HALF = 0.5f
    private const val SMOOTH_A = 3f
    private const val SMOOTH_B = 2f

    /** Grain is the picked spot's brightness spread, kept a little lower so the fill never looks noisier. */
    private const val GRAIN_STRENGTH = 0.8f
    private const val MAX_GRAIN = 0.15f

    /** The colour of a spot and how much its brightness varies (0..1), for [StrokeFill]. */
    data class Sample(val argb: Int, val grain: Float)

    /**
     * The colour around ([cx], [cy]) in [pixels] ([width] x [height]): a trimmed mean over the patch, the darkest
     * and brightest fifth left out, so a single noisy, dust or highlight pixel does not decide the colour.
     * Patch pixels outside the picture are skipped.
     */
    fun sample(pixels: IntArray, width: Int, height: Int, cx: Int, cy: Int, radius: Int = SAMPLE_RADIUS): Sample {
        require(pixels.size == width * height && width > 0 && height > 0) { "Pixels must be width * height" }
        val patch = ArrayList<Int>()
        for (y in max(0, cy - radius)..min(height - 1, cy + radius)) {
            for (x in max(0, cx - radius)..min(width - 1, cx + radius)) patch += pixels[y * width + x]
        }
        if (patch.isEmpty()) {
            val p = pixels[cy.coerceIn(0, height - 1) * width + cx.coerceIn(0, width - 1)]
            return Sample(p or ALPHA_MASK, 0f)
        }
        val sorted = patch.sortedBy(::luma)
        val trim = if (sorted.size >= MIN_TRIMMED) (sorted.size * TRIM_SHARE).toInt() else 0
        val kept = sorted.subList(trim, sorted.size - trim)
        var r = 0f
        var g = 0f
        var b = 0f
        kept.forEach {
            r += channel(it, RED_SHIFT)
            g += channel(it, GREEN_SHIFT)
            b += channel(it, 0)
        }
        val n = kept.size
        val mean = kept.sumOf { luma(it).toDouble() }.toFloat() / n
        val variance = kept.sumOf { ((luma(it) - mean) * (luma(it) - mean)).toDouble() }.toFloat() / n
        return Sample(pack(r / n, g / n, b / n), (sqrt(variance) / CHANNEL).coerceIn(0f, 1f))
    }

    /**
     * Paints the colour strokes of [erase] into [pixels], which hold the rectangle ([left], [top], [roiWidth] x
     * [roiHeight]) of a [imageWidth] x [imageHeight] picture. Each stroke's coverage is 1 in its core and falls off
     * smoothly towards the brush edge ([StrokeFill.softness]); overlapping parts of one stroke do not add up.
     * The colour is blended over the photo at [StrokeFill.opacity] with fine grain ([StrokeFill.grain]) taken from
     * the picked spot, so the patch keeps the surface's texture instead of reading as a flat disc.
     */
    @Suppress("LongParameterList")
    fun paint(
        pixels: IntArray,
        left: Int,
        top: Int,
        roiWidth: Int,
        roiHeight: Int,
        imageWidth: Int,
        imageHeight: Int,
        erase: ObjectErase,
    ) {
        require(pixels.size == roiWidth * roiHeight) { "Pixels must be roiWidth * roiHeight" }
        val side = min(imageWidth, imageHeight).toFloat()
        val coverage = FloatArray(pixels.size)
        erase.colourStrokes.forEach { stroke ->
            val fill = stroke.fill ?: return@forEach
            coverage.fill(0f)
            val r = max(stroke.radius * side, 1f)
            val core = r * (1f - fill.softness)
            val xs = stroke.points.filterIndexed { i, _ -> i % 2 == 0 }.map { it * imageWidth }
            val ys = stroke.points.filterIndexed { i, _ -> i % 2 == 1 }.map { it * imageHeight }
            val count = min(xs.size, ys.size)
            for (i in 0 until count) {
                val j = if (i + 1 < count) i + 1 else i
                segment(coverage, left, top, roiWidth, roiHeight, xs[i], ys[i], xs[j], ys[j], r, core)
            }
            blend(pixels, coverage, left, top, roiWidth, fill)
        }
    }

    /** Raises [coverage] along the segment (x0, y0)-(x1, y1) by the brush's radial fall-off. */
    @Suppress("LongParameterList")
    private fun segment(
        coverage: FloatArray,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        r: Float,
        core: Float,
    ) {
        val minX = max(left, (min(x0, x1) - r).toInt())
        val maxX = min(left + width - 1, (max(x0, x1) + r).toInt())
        val minY = max(top, (min(y0, y1) - r).toInt())
        val maxY = min(top + height - 1, (max(y0, y1) + r).toInt())
        val dx = x1 - x0
        val dy = y1 - y0
        val length2 = dx * dx + dy * dy
        for (y in minY..maxY) {
            val py = y + HALF
            for (x in minX..maxX) {
                val px = x + HALF
                val t = if (length2 > 0f) (((px - x0) * dx + (py - y0) * dy) / length2).coerceIn(0f, 1f) else 0f
                val ex = px - (x0 + t * dx)
                val ey = py - (y0 + t * dy)
                val d = sqrt(ex * ex + ey * ey)
                if (d >= r) continue
                val c = if (d <= core) 1f else smooth(1f - (d - core) / (r - core))
                val i = (y - top) * width + (x - left)
                if (c > coverage[i]) coverage[i] = c
            }
        }
    }

    private fun blend(pixels: IntArray, coverage: FloatArray, left: Int, top: Int, width: Int, fill: StrokeFill) {
        val fr = channel(fill.argb, RED_SHIFT)
        val fg = channel(fill.argb, GREEN_SHIFT)
        val fb = channel(fill.argb, 0)
        val grain = min(fill.grain, MAX_GRAIN) * GRAIN_STRENGTH * CHANNEL
        for (i in pixels.indices) {
            val a = coverage[i] * fill.opacity
            if (a <= 0f) continue
            val p = pixels[i]
            val noise = if (grain > 0f) grain * noise(left + i % width, top + i / width) else 0f
            val r = channel(p, RED_SHIFT) + (fr + noise - channel(p, RED_SHIFT)) * a
            val g = channel(p, GREEN_SHIFT) + (fg + noise - channel(p, GREEN_SHIFT)) * a
            val b = channel(p, 0) + (fb + noise - channel(p, 0)) * a
            pixels[i] = (p and ALPHA_MASK) or (pack(r, g, b) and ALPHA_MASK.inv())
        }
    }

    /** Deterministic noise in -1..1 for a pixel, so the preview and the saved photo get the same grain. */
    private fun noise(x: Int, y: Int): Float {
        var h = x * 374_761_393 + y * 668_265_263
        h = (h xor (h ushr 13)) * 1_274_126_177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 32_767.5f - 1f
    }

    private fun smooth(t: Float): Float = t * t * (SMOOTH_A - SMOOTH_B * t)

    private fun channel(argb: Int, shift: Int): Float = ((argb shr shift) and BYTE).toFloat()

    private fun luma(argb: Int): Float =
        LUMA_R * channel(argb, RED_SHIFT) + LUMA_G * channel(argb, GREEN_SHIFT) + LUMA_B * channel(argb, 0)

    private fun pack(r: Float, g: Float, b: Float): Int =
        ALPHA_MASK or (r.roundToInt().coerceIn(0, BYTE) shl RED_SHIFT) or
            (g.roundToInt().coerceIn(0, BYTE) shl GREEN_SHIFT) or b.roundToInt().coerceIn(0, BYTE)
}
