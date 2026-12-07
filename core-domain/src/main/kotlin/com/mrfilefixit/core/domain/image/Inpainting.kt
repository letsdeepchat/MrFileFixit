@file:Suppress("MagicNumber") // Patch sizes and search counts are tuning values, named where they matter.

package com.mrfilefixit.core.domain.image

import kotlin.random.Random

/**
 * Fills a hole in a picture from its surroundings, on the phone, with no model and no network: exemplar-based
 * synthesis (in the spirit of Efros and Leung's texture synthesis, with Ashikhmin's coherence search). The hole is
 * filled from its edge inwards; each pixel takes the colour of the known pixel whose 7 × 7 neighbourhood best
 * matches what is already around it. Candidates are the continuations of the neighbours' sources (which keeps
 * lines, edges and textures going) plus random known pixels, half of them from close to the hole (the most
 * likely match) and half from anywhere. A second pass then re-matches every filled pixel against complete
 * neighbourhoods, which removes the seams and stray pixels a single edge-inwards pass leaves. Plain backgrounds,
 * walls, sky, grass, skin and paper come out clean; a large object in front of a detailed scene can look smeared.
 */
object Inpainting {
    private const val PATCH_RADIUS = 3
    private const val RANDOM_CANDIDATES = 48
    private const val REFINE_CANDIDATES = 24
    private const val MIN_LOCAL_RADIUS = 24
    private const val LOCAL_TRIES = 8
    private const val NO_SOURCE = -1

    /**
     * Replaces the pixels of [argb] (row-major, [width] × [height]) where [mask] is true. Pixels outside the mask
     * are never changed. Does nothing when nothing is masked or nothing is known.
     */
    fun fill(argb: IntArray, width: Int, height: Int, mask: BooleanArray, random: Random = Random(SEED)) {
        require(argb.size == width * height && mask.size == argb.size) { "Pixels and mask must be width × height" }
        val knownCount = mask.count { !it }
        if (knownCount == 0 || knownCount == argb.size) return
        // Primitive array: a boxed List<Int> of every known pixel cost up to 800,000 objects per job.
        val knownPixels = IntArray(knownCount)
        var k = 0
        for (i in mask.indices) if (!mask[i]) knownPixels[k++] = i
        val original = BooleanArray(argb.size) { !mask[it] }
        val filled = original.copyOf()
        val source = IntArray(argb.size) { if (original[it]) it else NO_SOURCE }
        val search = Search(width, height, original, knownPixels, localRadius(mask, width), random)
        val order = fillOrder(width, height, original)
        order.forEach { p ->
            val best = bestSource(argb, p, filled, source, search, RANDOM_CANDIDATES)
            argb[p] = if (best >= 0) argb[best] else averageAround(argb, width, height, p, filled)
            source[p] = best
            filled[p] = true
        }
        // Refinement: every neighbourhood is now complete, so matches are judged on all sides of the pixel.
        order.forEach { p ->
            val best = bestSource(argb, p, filled, source, search, REFINE_CANDIDATES)
            if (best >= 0) {
                argb[p] = argb[best]
                source[p] = best
            }
        }
    }

    /** Where candidates come from: the picture's known pixels, and a window around the hole for local ones. */
    private class Search(
        val width: Int,
        val height: Int,
        val original: BooleanArray,
        val known: IntArray,
        val localRadius: Int,
        val random: Random,
    ) {
        /** A random known pixel near (x, y), or any known pixel when none turns up nearby. */
        fun local(x: Int, y: Int): Int {
            repeat(LOCAL_TRIES) {
                val cx = x + random.nextInt(-localRadius, localRadius + 1)
                val cy = y + random.nextInt(-localRadius, localRadius + 1)
                if (cx in 0 until width && cy in 0 until height && original[cy * width + cx]) return cy * width + cx
            }
            return global()
        }

        fun global(): Int = known[random.nextInt(known.size)]
    }

    /** Twice the hole's larger side (at least [MIN_LOCAL_RADIUS]): the band of picture most like what is hidden. */
    private fun localRadius(mask: BooleanArray, width: Int): Int {
        var minX = Int.MAX_VALUE
        var maxX = -1
        var minY = Int.MAX_VALUE
        var maxY = -1
        for (i in mask.indices) {
            if (!mask[i]) continue
            val x = i % width
            val y = i / width
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        return maxOf(MIN_LOCAL_RADIUS, 2 * maxOf(maxX - minX + 1, maxY - minY + 1))
    }

    /** Masked pixels from the edge of the hole inwards (breadth-first from the known pixels). */
    internal fun fillOrder(width: Int, height: Int, known: BooleanArray): IntArray {
        val seen = known.copyOf()
        val queue = IntArray(known.size)
        var head = 0
        var tail = 0
        val order = IntArray(known.count { !it })
        var n = 0
        for (p in known.indices) {
            if (!known[p]) continue
            val x = p % width
            val y = p / width
            if (neighbours4(x, y, width, height).any { !known[it] }) queue[tail++] = p
        }
        while (head < tail) {
            val p = queue[head++]
            for (q in neighbours4(p % width, p / width, width, height)) {
                if (!seen[q]) {
                    seen[q] = true
                    order[n++] = q
                    queue[tail++] = q
                }
            }
        }
        return order.copyOf(n)
    }

    private fun bestSource(
        argb: IntArray,
        p: Int,
        filled: BooleanArray,
        source: IntArray,
        search: Search,
        randomCandidates: Int,
    ): Int {
        val width = search.width
        val height = search.height
        val original = search.original
        val px = p % width
        val py = p / width
        var best = NO_SOURCE
        var bestScore = Long.MAX_VALUE
        val tryCandidate = { c: Int ->
            if (c >= 0 && original[c]) {
                val score = patchDistance(argb, width, height, px, py, c % width, c / width, original, filled)
                if (score < bestScore) {
                    bestScore = score
                    best = c
                }
            }
        }
        // Coherence: continue the source of each filled or known neighbour.
        for (dy in -1..1) {
            for (dx in -1..1) {
                val qx = px + dx
                val qy = py + dy
                if ((dx == 0 && dy == 0) || qx !in 0 until width || qy !in 0 until height) continue
                val q = qy * width + qx
                val s = source[q]
                if (!filled[q] || s < 0) continue
                val sx = s % width - dx
                val sy = s / width - dy
                if (sx in 0 until width && sy in 0 until height) tryCandidate(sy * width + sx)
            }
        }
        repeat(randomCandidates) { i -> tryCandidate(if (i % 2 == 0) search.local(px, py) else search.global()) }
        return best
    }

    /**
     * Mean squared colour difference between the patch around (px, py) and the one around (cx, cy), over the
     * offsets where the target side is already known or filled and the candidate side is original. Patches with
     * nothing to compare score worst.
     */
    @Suppress("LongParameterList")
    private fun patchDistance(
        argb: IntArray,
        width: Int,
        height: Int,
        px: Int,
        py: Int,
        cx: Int,
        cy: Int,
        original: BooleanArray,
        filled: BooleanArray,
    ): Long {
        var sum = 0L
        var count = 0
        for (dy in -PATCH_RADIUS..PATCH_RADIUS) {
            val ty = py + dy
            val sy = cy + dy
            if (ty !in 0 until height || sy !in 0 until height) continue
            for (dx in -PATCH_RADIUS..PATCH_RADIUS) {
                val tx = px + dx
                val sx = cx + dx
                if (tx !in 0 until width || sx !in 0 until width) continue
                val t = ty * width + tx
                val s = sy * width + sx
                if (!filled[t] || !original[s]) continue
                sum += colourDistance(argb[t], argb[s])
                count++
            }
        }
        return if (count == 0) Long.MAX_VALUE else sum * PRECISION / count
    }

    private fun colourDistance(a: Int, b: Int): Int {
        val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
        val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db
    }

    /** Fallback when no candidate fits: the average of the filled neighbours. */
    private fun averageAround(argb: IntArray, width: Int, height: Int, p: Int, filled: BooleanArray): Int {
        var r = 0
        var g = 0
        var b = 0
        var a = 0
        var n = 0
        val px = p % width
        val py = p / width
        for (dy in -1..1) {
            for (dx in -1..1) {
                val x = px + dx
                val y = py + dy
                if (x !in 0 until width || y !in 0 until height || !filled[y * width + x]) continue
                val c = argb[y * width + x]
                a += c ushr 24
                r += c shr 16 and 0xFF
                g += c shr 8 and 0xFF
                b += c and 0xFF
                n++
            }
        }
        if (n == 0) return argb[p]
        return (a / n shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
    }

    private fun neighbours4(x: Int, y: Int, width: Int, height: Int): List<Int> = buildList(4) {
        if (x > 0) add(y * width + x - 1)
        if (x < width - 1) add(y * width + x + 1)
        if (y > 0) add((y - 1) * width + x)
        if (y < height - 1) add((y + 1) * width + x)
    }

    private const val PRECISION = 16L
    private const val SEED = 20_261_121
}
