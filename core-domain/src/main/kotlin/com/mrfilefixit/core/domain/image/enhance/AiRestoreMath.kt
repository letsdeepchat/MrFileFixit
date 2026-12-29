package com.mrfilefixit.core.domain.image.enhance

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The pure maths around AI restore (the bundled Real-ESRGAN model that Pixel clarity runs on the phone).
 *
 * A restoration model works best when it sees the picture at the size its real detail fits in. A soft photo saved
 * at 1600 px often holds no more detail than a sharp 400 px one; shown at 1600 px the model treats the blur as
 * intended and leaves it, shown at 400 px it rebuilds crisp edges four times larger. So:
 *
 * 1. [aiLongSide] measures that size: the smallest long side the picture can be shrunk to and enlarged back from
 *    without visibly losing anything ([MAX_LOSS] levels of luminance, root mean square).
 * 2. The model runs on the picture at that size and enlarges it four times.
 * 3. [combine] puts back the original's own fine detail that the shrunken copy did not carry ("detail transfer"),
 *    with noise coring so grain does not return, then mixes the result with the original by the strength slider.
 *    A sharp large photo therefore keeps every real detail, and a soft one gets the model's clean edges.
 */
object AiRestoreMath {
    /** The model's input tile and how much context each tile reads around the part it keeps. */
    const val TILE = 128
    const val TILE_PAD = 10
    const val SCALE = 4

    /** Long side limits of the picture fed to the model: enough for faces, small enough to run in seconds. */
    const val MIN_SIDE = 256
    const val MAX_SIDE = 512

    /** Long side of the copy that [aiLongSide] measures on. */
    const val SAMPLE_SIDE = 768

    /** Luminance levels (RMS) a shrink-and-enlarge may lose and still count as "nothing lost". */
    const val MAX_LOSS = 2f

    /** Share of the original's fine detail put back, and its noise coring. */
    const val DETAIL_SHARE = 0.8f
    const val DETAIL_CORING = 3f
    const val DETAIL_NOISE_FACTOR = 2.5f

    /** Levels a restored value may go past both the original and the model before it counts as a halo. */
    const val HALO_MARGIN = 2

    /** Levels a restored value may go past the original's local range (see [LocalRange]). */
    const val RANGE_MARGIN = 1

    /** Widest neighbourhood [LocalRange] looks at, in output pixels. */
    const val MAX_HALO_RADIUS = 12

    private val CANDIDATES = intArrayOf(256, 288, 320, 384, 448, 512)

    /**
     * Long side to feed the model, for a picture whose long side is [sourceLongSide], measured on [sample]
     * (`sampleWidth x sampleHeight` packed ARGB, the picture scaled to at most [SAMPLE_SIDE]).
     */
    fun aiLongSide(sample: IntArray, sampleWidth: Int, sampleHeight: Int, sourceLongSide: Int): Int {
        require(sample.size == sampleWidth * sampleHeight) { "sample must be width * height" }
        val sampleLong = max(sampleWidth, sampleHeight)
        val cap = min(sourceLongSide, MAX_SIDE)
        if (cap <= MIN_SIDE) return max(1, cap)
        for (side in CANDIDATES) {
            if (side >= cap || side >= sampleLong) break
            if (shrinkLoss(sample, sampleWidth, sampleHeight, side) <= MAX_LOSS) return side
        }
        return cap
    }

    /** Luminance RMS lost by shrinking [pixels] to a long side of [side] and enlarging back. */
    fun shrinkLoss(pixels: IntArray, width: Int, height: Int, side: Int): Float {
        val (w, h) = fit(width, height, side)
        val small = LanczosResampler(width, height, w, h).resize(pixels)
        val back = LanczosResampler(w, h, width, height).resize(small)
        var sum = 0.0
        for (i in pixels.indices) {
            val d = luma(pixels[i]) - luma(back[i])
            sum += d * d
        }
        return sqrt(sum / pixels.size).toFloat()
    }

    /** [width] x [height] scaled so its long side is [side], at least 1 x 1. */
    fun fit(width: Int, height: Int, side: Int): Pair<Int, Int> {
        val scale = side.toFloat() / max(width, height)
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    /** One model tile: read [TILE] x [TILE] from ([readX], [readY]), keep the [keep] part of its result. */
    data class Tile(val readX: Int, val readY: Int, val keepX: Int, val keepY: Int, val keepW: Int, val keepH: Int)

    /**
     * Tiles covering a `width x height` picture. Every kept part has at least [TILE_PAD] pixels of real context on
     * each side that is not the picture's border, so tile seams do not show. A picture smaller than a tile is read
     * from (0, 0) and the caller pads the rest by repeating edge pixels.
     */
    fun tiles(width: Int, height: Int): List<Tile> {
        require(width > 0 && height > 0) { "Sizes must be positive" }
        val step = TILE - 2 * TILE_PAD
        val out = ArrayList<Tile>()
        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val readX = (x - TILE_PAD).coerceIn(0, max(0, width - TILE))
                val readY = (y - TILE_PAD).coerceIn(0, max(0, height - TILE))
                out += Tile(readX, readY, x, y, min(step, width - x), min(step, height - y))
            }
        }
        return out
    }

    /** Coring threshold for the detail put back, from the picture's noise level. */
    fun detailCoring(noiseSigma: Float): Float = DETAIL_CORING + DETAIL_NOISE_FACTOR * noiseSigma

    /**
     * Final pixels for [count] pixels from [offset], written into [original]: `restored = ai + share * core(original
     * - low)` then `original + strength * (restored - original)`, per channel. [ai] is the model's result, [low] the
     * shrunken copy the model saw, both enlarged to the output size. Alpha of [original] is kept. Each restored value
     * is kept between the original and the model ([limitHalo]) and, with [range], inside the original's local range,
     * so hard edges get no bright rim or dark band.
     */
    @Suppress("LongParameterList")
    fun combine(
        original: IntArray,
        ai: IntArray,
        low: IntArray,
        offset: Int,
        count: Int,
        strength: Float,
        coring: Float,
        range: LocalRange? = null,
    ) {
        val s = strength.coerceIn(0f, 1f)
        for (i in offset until offset + count) {
            val o = original[i]
            val a = ai[i]
            val l = low[i]
            var out = o and ALPHA_MASK
            var shift = RED_SHIFT
            while (shift >= 0) {
                val oc = (o shr shift) and CHANNEL
                val ac = (a shr shift) and CHANNEL
                val detail = (oc - ((l shr shift) and CHANNEL)).toFloat()
                var restored = limitHalo(ac + DETAIL_SHARE * core(detail, coring), oc, ac)
                if (range != null) restored = range.limit(restored, i - offset, shift, oc)
                val v = (oc + s * (restored - oc)).roundToInt().coerceIn(0, CHANNEL)
                out = out or (v shl shift)
                shift -= BYTE_BITS
            }
            original[i] = out
        }
    }

    /**
     * Keeps a restored channel value between the original's and the model's (plus [HALO_MARGIN]). Along a hard edge
     * the model already draws the edge crisply and the original's own edge detail points the same way; adding both
     * overshoots into a bright or dark rim (the halo). Fine texture the model smoothed away lies between the two
     * values, so it is still put back in full.
     */
    fun limitHalo(restored: Float, original: Int, ai: Int): Float {
        val lo = min(original, ai) - HALO_MARGIN
        val hi = max(original, ai) + HALO_MARGIN
        return restored.coerceIn(lo.toFloat(), hi.toFloat())
    }

    /**
     * Radius of the neighbourhood [LocalRange] looks at, for an output whose long side is [outputLongSide] made from
     * a model input whose long side is [aiSide]: one model pixel, enlarged to the output, is the widest an edge the
     * model sharpens can have been blurred, so a crisp edge always stays inside the original's local range.
     */
    fun haloRadius(outputLongSide: Int, aiSide: Int): Int =
        ceil(outputLongSide.toFloat() / max(1, aiSide)).toInt().coerceIn(1, MAX_HALO_RADIUS)

    /**
     * Per channel minimum and maximum of the original picture around each pixel of a band, within [radius] pixels
     * (a square window). [limit] keeps a restored value inside that range plus [RANGE_MARGIN]: the model and the
     * detail put back may make an edge crisper, but never draw a rim brighter or a band darker than anything the
     * original has next to it. Those rims, a few pixels wide along hard edges, are the halo.
     *
     * With [smooth] the range is taken over a 3 x 3 average of the original, so single noisy pixels do not widen it:
     * otherwise the pixels along an edge could all sit at the darkest or brightest grain of their neighbourhood,
     * which shows as a thin band.
     *
     * [pixels] holds `rows` rows of `width` packed ARGB pixels; the band is the [count] rows from row [first], and the
     * rows around it are context (as many as the picture has, up to [radius]).
     */
    @Suppress("LongParameterList")
    class LocalRange(
        pixels: IntArray,
        width: Int,
        rows: Int,
        radius: Int,
        first: Int,
        count: Int,
        smooth: Boolean = true,
    ) {
        private val lows = IntArray(count * width)
        private val highs = IntArray(count * width)

        init {
            require(pixels.size >= width * rows && first >= 0 && first + count <= rows) { "band outside the rows" }
            val n = width * rows
            val channel = IntArray(n)
            val hMin = IntArray(n)
            val hMax = IntArray(n)
            val line = IntArray(max(width, rows))
            val lineMin = IntArray(line.size)
            val lineMax = IntArray(line.size)
            val scratchA = IntArray(line.size)
            val scratchB = IntArray(line.size)
            var shift = RED_SHIFT
            while (shift >= 0) {
                for (i in 0 until n) channel[i] = (pixels[i] shr shift) and CHANNEL
                if (smooth) boxBlur3(channel, width, rows, hMin)
                for (y in 0 until rows) {
                    channel.copyInto(line, 0, y * width, y * width + width)
                    sliding(line, width, radius, lineMin, scratchA, scratchB, takeMax = false)
                    sliding(line, width, radius, lineMax, scratchA, scratchB, takeMax = true)
                    lineMin.copyInto(hMin, y * width, 0, width)
                    lineMax.copyInto(hMax, y * width, 0, width)
                }
                for (x in 0 until width) {
                    for (y in 0 until rows) line[y] = hMin[y * width + x]
                    sliding(line, rows, radius, lineMin, scratchA, scratchB, takeMax = false)
                    for (y in 0 until rows) line[y] = hMax[y * width + x]
                    sliding(line, rows, radius, lineMax, scratchA, scratchB, takeMax = true)
                    for (y in 0 until count) {
                        val i = y * width + x
                        lows[i] = lows[i] or (lineMin[first + y] shl shift)
                        highs[i] = highs[i] or (lineMax[first + y] shl shift)
                    }
                }
                shift -= BYTE_BITS
            }
        }

        /**
         * [value] of the channel at [shift] of band pixel [index], kept within the local range plus the margin. The
         * pixel's own [original] value is always allowed, so a fine bright or dark point of real detail stays.
         */
        fun limit(value: Float, index: Int, shift: Int, original: Int): Float {
            val lo = min((lows[index] shr shift) and CHANNEL, original) - RANGE_MARGIN
            val hi = max((highs[index] shr shift) and CHANNEL, original) + RANGE_MARGIN
            return value.coerceIn(lo.toFloat(), hi.toFloat())
        }

        private companion object {
            /** 3 x 3 mean of [values] (`width x rows`) in place, repeating the edge pixels; [scratch] is as large. */
            fun boxBlur3(values: IntArray, width: Int, rows: Int, scratch: IntArray) {
                for (y in 0 until rows) {
                    val row = y * width
                    for (x in 0 until width) {
                        val l = values[row + max(0, x - 1)]
                        val r = values[row + min(width - 1, x + 1)]
                        scratch[row + x] = l + values[row + x] + r
                    }
                }
                for (y in 0 until rows) {
                    val up = max(0, y - 1) * width
                    val down = min(rows - 1, y + 1) * width
                    val row = y * width
                    for (x in 0 until width) {
                        values[row + x] = (scratch[up + x] + scratch[row + x] + scratch[down + x] + BOX_HALF) / BOX_AREA
                    }
                }
            }

            const val BOX_AREA = 9
            const val BOX_HALF = 4

            /**
             * Minimum (or maximum) of every window of `2 * radius + 1` values of [src], clipped at the ends, in
             * three passes whatever the radius (van Herk / Gil-Werman). At the very ends the window can reach a few
             * values further, which only widens the range there.
             */
            @Suppress("LongParameterList")
            fun sliding(
                src: IntArray,
                n: Int,
                radius: Int,
                out: IntArray,
                g: IntArray,
                h: IntArray,
                takeMax: Boolean,
            ) {
                val w = 2 * radius + 1
                fun pick(a: Int, b: Int) = if (takeMax) max(a, b) else min(a, b)
                for (i in 0 until n) g[i] = if (i % w == 0) src[i] else pick(g[i - 1], src[i])
                for (i in n - 1 downTo 0) h[i] = if (i == n - 1 || (i + 1) % w == 0) src[i] else pick(h[i + 1], src[i])
                for (i in 0 until n) out[i] = pick(h[max(0, i - radius)], g[min(n - 1, i + radius)])
            }
        }
    }

    /** Soft coring: differences below [coring] fade to zero, so noise is not put back. */
    fun core(detail: Float, coring: Float): Float {
        val magnitude = abs(detail)
        return if (magnitude >= coring || coring <= 0f) detail else detail * magnitude / coring
    }

    /** Noise level (luminance standard deviation) of a picture, as Pixel clarity measures it. */
    fun noiseSigma(pixels: IntArray, width: Int, height: Int): Float {
        val y = FloatArray(pixels.size) { luma(pixels[it]) }
        return NoiseEstimate().apply { addRows(y, width, height, 0, height) }.sigma
    }

    /** 64-bit FNV-1a hash of pixels and size, to recognise the same picture again (the live preview's cache). */
    fun fingerprint(pixels: IntArray, width: Int, height: Int): Long {
        var h = FNV_OFFSET
        fun mix(v: Int) {
            h = (h xor (v.toLong() and INT_MASK)) * FNV_PRIME
        }
        mix(width)
        mix(height)
        for (p in pixels) mix(p)
        return h
    }

    private fun luma(argb: Int): Float =
        NaturalEnhancer.luma((argb shr RED_SHIFT) and CHANNEL, (argb shr GREEN_SHIFT) and CHANNEL, argb and CHANNEL)

    private const val CHANNEL = 255
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val BYTE_BITS = 8
    private const val ALPHA_MASK = -0x1000000
    private const val FNV_OFFSET = -0x340d631b7bdddcdbL
    private const val FNV_PRIME = 0x100000001b3L
    private const val INT_MASK = 0xFFFFFFFFL
}
