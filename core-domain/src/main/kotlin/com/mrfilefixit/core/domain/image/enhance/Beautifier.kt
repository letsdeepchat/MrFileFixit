package com.mrfilefixit.core.domain.image.enhance

import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.ensureActive

/**
 * Beautify, the portrait half of Enhance. It runs on the phone with no model and no download:
 *
 * * **Skin smoothing.** Each colour channel is blurred (two box passes, close to a Gaussian, radius scaled to the
 *   photo) and mixed back only where the pixel looks like skin ([NaturalEnhancer.skinWeight]) and only where the
 *   blur is close to the pixel. Eyes, lashes, lips, hair and outlines differ a lot from their blur, so they are left
 *   sharp; blotches and fine pores, which differ a little, are evened out. A share of the fine texture is kept
 *   ([TEXTURE_KEEP]) so skin does not look plastic.
 * * **Balanced exposure.** [Grade] moves the median brightness toward a pleasant mid level with a gamma curve, lifts
 *   deep shadows a little and adds a soft S-curve.
 * * **Colour grading.** A light warm tone (a little more red, a little less blue in mid tones and highlights), the
 *   look portrait apps use, at most [WARMTH] of a channel.
 *
 * Everything scales with strength (0..1); at 0 the photo is unchanged.
 */
object Beautifier {
    private const val CHANNEL = 0xFF
    private const val ALPHA_MASK = -0x1000000
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8

    private const val RADIUS_STEP = 220
    private const val MIN_RADIUS = 2
    private const val MAX_RADIUS = 10

    /** Pixel-to-blur luma difference (0..255) at which smoothing has faded to about a third. */
    private const val EDGE_LEVEL = 14f
    private const val SMOOTH_MAX = 0.9f
    private const val TEXTURE_KEEP = 0.2f

    /** Rows of context each band needs: two box passes of the largest radius. */
    const val HALO = 2 * MAX_RADIUS

    /** Blur radius for a photo of this size: about 1/220 of the short side, 2..10 pixels. */
    fun radiusFor(width: Int, height: Int): Int = (min(width, height) / RADIUS_STEP).coerceIn(MIN_RADIUS, MAX_RADIUS)

    /** Skin smoothing over a whole photo, band by band, reading [HALO] rows of context above and below each band. */
    @Suppress("LongParameterList")
    suspend fun smoothInBands(
        width: Int,
        height: Int,
        strength: Float,
        bandRows: Int,
        read: (top: Int, count: Int, into: IntArray, offset: Int) -> Unit,
        write: (top: Int, count: Int, from: IntArray, offset: Int) -> Unit,
    ) {
        require(width > 0 && height > 0 && bandRows > 0) { "Sizes must be positive" }
        if (strength <= 0f) return
        val radius = radiusFor(width, height)
        var top = 0
        var above: IntArray? = null
        while (top < height) {
            coroutineContext.ensureActive()
            val bottom = min(height, top + bandRows)
            val haloAbove = min(HALO, top)
            val readBottom = min(height, bottom + HALO)
            val rows = haloAbove + (readBottom - top)
            val buffer = IntArray(width * rows)
            above?.copyInto(buffer, 0)
            read(top, readBottom - top, buffer, haloAbove * width)
            // The next band's context above must be the original pixels, so keep them before smoothing.
            val keep = min(HALO, bottom)
            val bandEnd = (haloAbove + bottom - top) * width
            above = buffer.copyOfRange(bandEnd - keep * width, bandEnd)
            val smoothed = smooth(buffer, width, rows, strength, radius)
            write(top, bottom - top, smoothed, haloAbove * width)
            top = bottom
        }
    }

    /** Skin smoothing of a [width] x [height] picture; returns a new array. */
    fun smooth(
        pixels: IntArray,
        width: Int,
        height: Int,
        strength: Float,
        radius: Int = radiusFor(width, height),
    ): IntArray {
        require(pixels.size >= width * height) { "Too few pixels" }
        val amount = strength.coerceIn(0f, 1f)
        if (amount == 0f) return pixels.copyOf()
        val red = channel(pixels, width, height, RED_SHIFT)
        val green = channel(pixels, width, height, GREEN_SHIFT)
        val blue = channel(pixels, width, height, 0)
        val (br, bg, bb) = listOf(red, green, blue).map {
            boxBlur(boxBlur(it, width, height, radius), width, height, radius)
        }
        val out = IntArray(width * height)
        for (i in 0 until width * height) {
            val argb = pixels[i]
            val r = red[i]
            val g = green[i]
            val b = blue[i]
            val skin = NaturalEnhancer.skinWeight(r.toInt(), g.toInt(), b.toInt())
            if (skin <= 0f) {
                out[i] = argb
                continue
            }
            val diff = NaturalEnhancer.luma(r.toInt(), g.toInt(), b.toInt()) -
                NaturalEnhancer.luma(br[i].toInt(), bg[i].toInt(), bb[i].toInt())
            val edge = exp(-(diff / EDGE_LEVEL).pow(2))
            val mix = amount * SMOOTH_MAX * (1f - TEXTURE_KEEP) * skin * edge
            out[i] = (argb and ALPHA_MASK) or
                (mixed(r, br[i], mix) shl RED_SHIFT) or
                (mixed(g, bg[i], mix) shl GREEN_SHIFT) or
                mixed(b, bb[i], mix)
        }
        return out
    }

    private fun mixed(value: Float, blur: Float, mix: Float): Int =
        (value + (blur - value) * mix).roundToInt().coerceIn(0, CHANNEL)

    private fun channel(pixels: IntArray, width: Int, height: Int, shift: Int): FloatArray =
        FloatArray(width * height) { ((pixels[it] shr shift) and CHANNEL).toFloat() }

    /** Separable box blur with clamped edges, as a running sum: cost does not grow with [radius]. */
    internal fun boxBlur(src: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        val span = 2 * radius + 1
        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (k in -radius..radius) sum += src[row + k.coerceIn(0, width - 1)]
            for (x in 0 until width) {
                tmp[row + x] = sum / span
                sum += src[row + (x + radius + 1).coerceAtMost(width - 1)] - src[row + (x - radius).coerceAtLeast(0)]
            }
        }
        for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) sum += tmp[k.coerceIn(0, height - 1) * width + x]
            for (y in 0 until height) {
                out[y * width + x] = sum / span
                sum += tmp[(y + radius + 1).coerceAtMost(height - 1) * width + x] -
                    tmp[(y - radius).coerceAtLeast(0) * width + x]
            }
        }
        return out
    }

    /**
     * Exposure balance and colour grade, built once from a [sample] of the photo and then applied pixel by pixel
     * (so a large photo can be done band by band with the same curve).
     */
    class Grade private constructor(private val lut: IntArray, private val warmth: Float) {
        fun apply(pixels: IntArray, offset: Int = 0, count: Int = pixels.size - offset) {
            for (i in offset until offset + count) pixels[i] = applyPixel(pixels[i])
        }

        fun applyPixel(argb: Int): Int {
            val r = (argb shr RED_SHIFT) and CHANNEL
            val g = (argb shr GREEN_SHIFT) and CHANNEL
            val b = argb and CHANNEL
            val y = NaturalEnhancer.luma(r, g, b)
            // The luminance change is added to every channel, so the hue stays; then the warm tone on top.
            val lift = lut[y.roundToInt().coerceIn(0, CHANNEL)] - y
            val tone = (y / CHANNEL) * warmth
            val nr = (r + lift + tone).roundToInt().coerceIn(0, CHANNEL)
            val ng = (g + lift).roundToInt().coerceIn(0, CHANNEL)
            val nb = (b + lift - tone).roundToInt().coerceIn(0, CHANNEL)
            return (argb and ALPHA_MASK) or (nr shl RED_SHIFT) or (ng shl GREEN_SHIFT) or nb
        }

        companion object {
            private const val TARGET_MEDIAN = 0.48f
            private const val MIN_GAMMA = 0.7f
            private const val MAX_GAMMA = 1.4f
            private const val SHADOW_LIFT = 0.06f
            private const val S_CURVE = 0.12f
            private const val WARMTH = 7f
            private const val HALF = 0.5f

            /** The curve for a photo whose pixels include [sample], at [strength] 0..1. */
            fun from(sample: IntArray, strength: Float): Grade {
                val s = strength.coerceIn(0f, 1f)
                val histogram = IntArray(CHANNEL + 1)
                sample.forEach { argb ->
                    val r = (argb shr RED_SHIFT) and CHANNEL
                    val y = NaturalEnhancer.luma(r, (argb shr GREEN_SHIFT) and CHANNEL, argb and CHANNEL)
                    histogram[y.roundToInt().coerceIn(0, CHANNEL)]++
                }
                val median = median(histogram, sample.size).coerceIn(1, CHANNEL - 1) / CHANNEL.toFloat()
                val gamma = (ln(TARGET_MEDIAN) / ln(median)).coerceIn(MIN_GAMMA, MAX_GAMMA)
                val lut = IntArray(CHANNEL + 1) { level ->
                    val v = level / CHANNEL.toFloat()
                    var g = v.pow(1f + (gamma - 1f) * s)
                    g += SHADOW_LIFT * s * (1f - g).pow(2) * g * 4f
                    g += S_CURVE * s * (g - HALF) * (1f - abs(2f * g - 1f))
                    (g.coerceIn(0f, 1f) * CHANNEL).roundToInt()
                }
                return Grade(lut, WARMTH * s)
            }

            private fun median(histogram: IntArray, total: Int): Int {
                if (total == 0) return CHANNEL / 2
                var seen = 0
                histogram.forEachIndexed { level, count ->
                    seen += count
                    if (seen * 2 >= total) return level
                }
                return CHANNEL / 2
            }

            /** For tests: the largest change any level gets. */
            internal fun maxShift(grade: Grade): Int = grade.lut.withIndex().maxOf { (i, v) -> abs(v - i) }
        }
    }
}
