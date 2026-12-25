package com.mrfilefixit.core.domain.image

import kotlin.math.exp
import kotlin.math.ln

/**
 * Clean-up of a person probability mask before it is snapped to the photo's edges ([PersonMatte]). All plain
 * code, on the small copy (about [PersonMatte.GRID_SIDE] on its long side), so it adds a few milliseconds.
 *
 * 1. **Keep only the subject ([keepConnected]).** Hysteresis on connected regions: the confident parts of the
 *    person (above [HIGH]) that are big enough are seeds, and only mask that is connected to a seed through at
 *    least [LOW] confidence survives. Specks around hair, neck and legs, a poster face or a bright patch of the
 *    background far from the person are dropped. Holes are never filled: background seen through a gap stays
 *    background.
 * 2. **Colour check of the uncertain rim ([colourRefine]).** Colour histograms of the sure person and the sure
 *    background give, for every pixel, how much more its colour looks like one than the other. Where the model is
 *    unsure (the band between [BAND_LOW] and [BAND_HIGH]), that evidence is added to the model's own (in log
 *    odds). A raised hand whose skin matches the face gets firmer, a chair or wall that matches the background
 *    and the gap between arm and body go transparent, while confident pixels are left to the model.
 */
object MaskRefinement {
    const val HIGH = 0.5f
    const val LOW = 0.2f

    /** A region of the mask is part of the subject when at least this share of the largest region. */
    const val MIN_REGION_SHARE = 0.08f

    private const val BAND_LOW = 0.03f
    private const val BAND_HIGH = 0.97f
    private const val SURE_PERSON = 0.8f
    private const val SURE_BACKGROUND = 0.1f
    private const val SURE_RADIUS = 2
    private const val SURE_FULL = 0.999f
    private const val COLOUR_WEIGHT = 1.2f
    private const val TINY = 1e-6f
    private const val CLAMP = 1e-4f
    private const val BINS = 16
    private const val BIN_SHIFT = 4
    private const val CHANNEL = 255f
    private const val CHANNEL_MAX = 255
    private const val AXES = 3
    private const val NONE = -1
    private const val MIN_SAMPLES = 64

    /** Both steps, then the subject check again: the colour step may have cut a region loose. */
    fun refine(image: Array<FloatArray>, confidence: FloatArray, width: Int, height: Int): FloatArray {
        val subject = keepConnected(confidence, width, height)
        return keepConnected(colourRefine(image, subject, width, height), width, height)
    }

    /**
     * [mask] with everything that is not connected to the subject set to 0. Seeds are the regions above [high] of
     * at least [minShare] of the largest one; a pixel survives when it is above [low] and 8-connected to a seed
     * through such pixels. Values of surviving pixels are unchanged. All zero when nothing is above [high].
     */
    fun keepConnected(
        mask: FloatArray,
        width: Int,
        height: Int,
        high: Float = HIGH,
        low: Float = LOW,
        minShare: Float = MIN_REGION_SHARE,
    ): FloatArray {
        val n = width * height
        require(mask.size == n) { "Mask must be width * height" }
        val label = IntArray(n) { NONE }
        val queue = IntArray(n)
        val areas = ArrayList<Int>()
        for (start in 0 until n) {
            if (mask[start] <= high || label[start] != NONE) continue
            val id = areas.size
            areas += flood(mask, width, height, start, high, label, id, queue)
        }
        val largest = areas.maxOrNull() ?: return FloatArray(n)
        val keep = BooleanArray(n)
        var head = 0
        var tail = 0
        for (i in 0 until n) {
            val id = label[i]
            if (id != NONE && areas[id] >= largest * minShare) {
                keep[i] = true
                queue[tail++] = i
            }
        }
        while (head < tail) {
            val p = queue[head++]
            forNeighbours(p, width, height) { q ->
                if (!keep[q] && mask[q] > low) {
                    keep[q] = true
                    queue[tail++] = q
                }
            }
        }
        return FloatArray(n) { if (keep[it]) mask[it] else 0f }
    }

    /** Labels the region above [threshold] that contains [start] with [id]; returns its size. */
    @Suppress("LongParameterList")
    private fun flood(
        mask: FloatArray,
        width: Int,
        height: Int,
        start: Int,
        threshold: Float,
        label: IntArray,
        id: Int,
        queue: IntArray,
    ): Int {
        var head = 0
        var tail = 0
        label[start] = id
        queue[tail++] = start
        while (head < tail) {
            val p = queue[head++]
            forNeighbours(p, width, height) { q ->
                if (label[q] == NONE && mask[q] > threshold) {
                    label[q] = id
                    queue[tail++] = q
                }
            }
        }
        return tail
    }

    private inline fun forNeighbours(p: Int, width: Int, height: Int, visit: (Int) -> Unit) {
        val x = p % width
        val y = p / width
        for (dy in -1..1) {
            val ny = y + dy
            if (ny < 0 || ny >= height) continue
            for (dx in -1..1) {
                val nx = x + dx
                if ((dx == 0 && dy == 0) || nx < 0 || nx >= width) continue
                visit(ny * width + nx)
            }
        }
    }

    /**
     * [mask] with its uncertain pixels corrected by colour: 16 x 16 x 16 RGB histograms of the sure person and
     * the sure background (both shrunk by a few pixels, so their own edges do not count), smoothed over
     * neighbouring bins. Unchanged when either side has too few samples to judge.
     */
    fun colourRefine(image: Array<FloatArray>, mask: FloatArray, width: Int, height: Int): FloatArray {
        val n = mask.size
        val bin = IntArray(n) { i ->
            val r = (image[0][i] * CHANNEL).toInt().coerceIn(0, CHANNEL_MAX) shr BIN_SHIFT
            val g = (image[1][i] * CHANNEL).toInt().coerceIn(0, CHANNEL_MAX) shr BIN_SHIFT
            val b = (image[2][i] * CHANNEL).toInt().coerceIn(0, CHANNEL_MAX) shr BIN_SHIFT
            (r * BINS + g) * BINS + b
        }
        val person = BoxSum.mean(FloatArray(n) { if (mask[it] > SURE_PERSON) 1f else 0f }, width, height, SURE_RADIUS)
        val back = BoxSum.mean(FloatArray(n) { if (mask[it] < SURE_BACKGROUND) 1f else 0f }, width, height, SURE_RADIUS)
        val front = FloatArray(BINS * BINS * BINS)
        val rear = FloatArray(BINS * BINS * BINS)
        var frontCount = 0
        var rearCount = 0
        for (i in 0 until n) {
            if (person[i] >= SURE_FULL) {
                front[bin[i]] += 1f
                frontCount++
            } else if (back[i] >= SURE_FULL) {
                rear[bin[i]] += 1f
                rearCount++
            }
        }
        if (frontCount < MIN_SAMPLES || rearCount < MIN_SAMPLES) return mask.copyOf()
        val f = smoothBins(front, frontCount.toFloat())
        val b = smoothBins(rear, rearCount.toFloat())
        return FloatArray(n) { i ->
            val p = mask[i]
            if (p <= BAND_LOW || p >= BAND_HIGH) {
                p
            } else {
                val looksLikePerson = (f[bin[i]] + TINY) / (f[bin[i]] + b[bin[i]] + 2 * TINY)
                sigmoid(logit(p) + COLOUR_WEIGHT * logit(looksLikePerson))
            }
        }
    }

    /** 3 x 3 x 3 box smoothing of a histogram (borders clamped), normalised to sum 1. */
    private fun smoothBins(h: FloatArray, total: Float): FloatArray {
        var cur = FloatArray(h.size) { h[it] / total }
        for (axis in 0 until AXES) {
            val stride = when (axis) {
                0 -> 1
                1 -> BINS
                else -> BINS * BINS
            }
            val next = FloatArray(h.size)
            for (i in cur.indices) {
                val c = (i / stride) % BINS
                val lo = if (c > 0) cur[i - stride] else cur[i]
                val hi = if (c < BINS - 1) cur[i + stride] else cur[i]
                next[i] = (lo + cur[i] + hi) / AXES
            }
            cur = next
        }
        return cur
    }

    private fun logit(p: Float): Float {
        val c = p.coerceIn(CLAMP, 1f - CLAMP)
        return ln(c / (1f - c))
    }

    private fun sigmoid(z: Float): Float = 1f / (1f + exp(-z))
}
