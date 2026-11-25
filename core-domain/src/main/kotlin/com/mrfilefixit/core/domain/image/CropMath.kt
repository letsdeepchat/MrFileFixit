package com.mrfilefixit.core.domain.image

/** Which part of a crop frame a drag holds. */
enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

/** Pure frame arithmetic, unit tested: every result stays inside the photo and at least [minSide] across. */
object CropMath {
    /**
     * Moves [handle] of [rect] by ([dx], [dy]) in shares of the photo. [lockNormalized] is the locked frame
     * shape in normalised units (result aspect / photo aspect), or null for free-form.
     */
    @Suppress("CyclomaticComplexMethod")
    fun drag(
        rect: NormalizedRect,
        handle: CropHandle,
        dx: Float,
        dy: Float,
        lockNormalized: Float?,
        minSide: Float,
    ): NormalizedRect {
        if (handle == CropHandle.MOVE) {
            val mx = dx.coerceIn(-rect.left, 1f - rect.right)
            val my = dy.coerceIn(-rect.top, 1f - rect.bottom)
            return safe(rect.left + mx, rect.top + my, rect.right + mx, rect.bottom + my)
        }
        var l = rect.left
        var t = rect.top
        var r = rect.right
        var b = rect.bottom
        val west = handle in setOf(CropHandle.TOP_LEFT, CropHandle.LEFT, CropHandle.BOTTOM_LEFT)
        val east = handle in setOf(CropHandle.TOP_RIGHT, CropHandle.RIGHT, CropHandle.BOTTOM_RIGHT)
        val north = handle in setOf(CropHandle.TOP_LEFT, CropHandle.TOP, CropHandle.TOP_RIGHT)
        val south = handle in setOf(CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM, CropHandle.BOTTOM_RIGHT)
        if (west) l = (l + dx).coerceIn(0f, r - minSide)
        if (east) r = (r + dx).coerceIn(l + minSide, 1f)
        if (north) t = (t + dy).coerceIn(0f, b - minSide)
        if (south) b = (b + dy).coerceIn(t + minSide, 1f)
        if (lockNormalized == null) return safe(l, t, r, b)
        // Locked shape: the width leads, the height follows, then both shrink together if the height runs out.
        var w = r - l
        var h = w / lockNormalized
        val room = if (north) b else 1f - t
        if (h > room) {
            h = room
            w = h * lockNormalized
        }
        if (west) l = r - w else r = l + w
        if (north) t = b - h else b = t + h
        return safe(l, t, r, b)
    }

    /**
     * The largest frame of [lockNormalized] shape centred on the photo, or the whole photo for free-form. Same as
     * [NormalizedRect.centeredWithAspect] with the aspects already divided.
     */
    fun initial(lockNormalized: Float?): NormalizedRect =
        if (lockNormalized == null) NormalizedRect.FULL else NormalizedRect.centeredWithAspect(lockNormalized, 1f)

    /** Clamps away float rounding so the rect constructor's range checks always hold. */
    private fun safe(l: Float, t: Float, r: Float, b: Float): NormalizedRect {
        val left = l.coerceIn(0f, 1f - EPSILON)
        val top = t.coerceIn(0f, 1f - EPSILON)
        return NormalizedRect(left, top, r.coerceIn(left + EPSILON, 1f), b.coerceIn(top + EPSILON, 1f))
    }

    private const val EPSILON = 1e-4f
}
