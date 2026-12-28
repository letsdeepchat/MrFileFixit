@file:Suppress("MagicNumber") // Coordinates of hand-drawn vector ornaments, in points from the corner.

package com.mrfilefixit.core.processing.convert

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.withSave

/**
 * Vector ornaments for the premium biodata frames. Every motif is drawn once for the top-left corner in local
 * coordinates and mirrored into the other corners, so the four corners always match and nothing is a bitmap.
 */
internal object OrnamentPainter {
    private const val ROYAL_STEP = 9f
    private const val ROYAL_SQUARE = 7f
    private const val FILIGREE_SIZE = 74f
    private const val CURL = 5f
    private const val DOT = 1.8f
    private const val LINE = 1.2f
    private const val ROSE = 15f
    private const val LEAF = 16f
    private const val PETAL_ALPHA_STEP = 40
    private const val FULL_ALPHA = 255

    /** Stepped square brackets and a small square at each corner. */
    fun royalCorners(canvas: Canvas, outer: RectF, color: Int, accent: Int) {
        val stroke = stroke(color, LINE)
        val fill = fill(accent)
        eachCorner(canvas, outer) {
            // Two stepped L brackets inside the corner.
            for (i in 1..2) {
                val d = ROYAL_STEP * i + ROYAL_STEP
                val len = d + ROYAL_STEP * 2
                val path = Path().apply {
                    moveTo(d, len + d)
                    lineTo(d, d)
                    lineTo(len + d, d)
                }
                drawPath(path, stroke)
            }
            drawRect(
                ROYAL_STEP - ROYAL_SQUARE / 2,
                ROYAL_STEP - ROYAL_SQUARE / 2,
                ROYAL_STEP + ROYAL_SQUARE / 2,
                ROYAL_STEP + ROYAL_SQUARE / 2,
                fill,
            )
        }
        // A diamond in the middle of the top and bottom edges.
        listOf(outer.top, outer.bottom).forEach { y -> diamond(canvas, outer.centerX(), y, ROYAL_SQUARE, fill) }
    }

    /** Curled scrolls with a leaf and dots in each corner, and a small crest at the top and bottom centre. */
    fun filigree(canvas: Canvas, outer: RectF, color: Int) {
        val stroke = stroke(color, LINE)
        val fill = fill(color)
        eachCorner(canvas, outer) {
            val s = FILIGREE_SIZE
            // Outer sweep from one edge to the other, ending in curls.
            val sweep = Path().apply {
                moveTo(6f, s)
                cubicTo(6f, s * 0.45f, s * 0.45f, 6f, s, 6f)
            }
            drawPath(sweep, stroke)
            drawCircle(6f + CURL, s, CURL, stroke)
            drawCircle(s, 6f + CURL, CURL, stroke)
            // Inner sweep.
            val inner = Path().apply {
                moveTo(14f, s * 0.7f)
                cubicTo(14f, s * 0.35f, s * 0.35f, 14f, s * 0.7f, 14f)
            }
            drawPath(inner, stroke)
            // A leaf pointing into the page.
            val leaf = Path().apply {
                moveTo(16f, 16f)
                quadTo(34f, 20f, 36f, 36f)
                quadTo(20f, 34f, 16f, 16f)
                close()
            }
            drawPath(leaf, fill)
            drawCircle(s * 0.82f, 18f, DOT, fill)
            drawCircle(18f, s * 0.82f, DOT, fill)
            drawCircle(s * 0.6f, s * 0.36f, DOT, fill)
            drawCircle(s * 0.36f, s * 0.6f, DOT, fill)
        }
        listOf(
            outer.top to 1f,
            outer.bottom to -1f,
        ).forEach { (y, dir) -> crest(canvas, outer.centerX(), y, dir, stroke, fill) }
    }

    /** Rose clusters with leaves at the top-right and bottom-left corners, joined by a short vine. */
    fun floral(canvas: Canvas, outer: RectF, petal: Int, leaf: Int) {
        val leafFill = fill(leaf)
        val vine = stroke(leaf, LINE)
        listOf(
            Triple(outer.right, outer.top, -1f to 1f),
            Triple(outer.left, outer.bottom, 1f to -1f),
        ).forEach { (x, y, dirs) ->
            canvas.withSave {
                translate(x, y)
                scale(dirs.first, dirs.second)
                val v = Path().apply {
                    moveTo(0f, 120f)
                    cubicTo(20f, 80f, 10f, 40f, 40f, 20f)
                    cubicTo(70f, 4f, 100f, 14f, 130f, 0f)
                }
                drawPath(v, vine)
                leafAt(this, 30f, 58f, 1f, leafFill)
                leafAt(this, 82f, 12f, -1f, leafFill)
                leafAt(this, 52f, 30f, 1f, leafFill)
                rose(this, 26f, 26f, ROSE, petal)
                rose(this, 56f, 14f, ROSE * 0.7f, petal)
                rose(this, 14f, 56f, ROSE * 0.65f, petal)
            }
        }
    }

    private fun rose(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        // Layers of petals, lighter outside and darker in the middle.
        val rings = 4
        for (i in 0 until rings) {
            val radius = r * (1f - i * 0.22f)
            val paint = fill(
                color,
            ).apply { alpha = (FULL_ALPHA - (rings - 1 - i) * PETAL_ALPHA_STEP).coerceIn(0, FULL_ALPHA) }
            val petals = 5 + i
            for (p in 0 until petals) {
                val angle = Math.toRadians((360.0 / petals) * p + i * 17.0)
                val px = cx + (radius * 0.35f * kotlin.math.cos(angle)).toFloat()
                val py = cy + (radius * 0.35f * kotlin.math.sin(angle)).toFloat()
                canvas.drawCircle(px, py, radius * 0.55f, paint)
            }
        }
        canvas.drawCircle(cx, cy, r * 0.18f, fill(color))
    }

    private fun leafAt(canvas: Canvas, x: Float, y: Float, flip: Float, paint: Paint) {
        val path = Path().apply {
            moveTo(x, y)
            quadTo(x + LEAF * 0.5f, y - LEAF * 0.5f * flip, x + LEAF, y)
            quadTo(x + LEAF * 0.5f, y + LEAF * 0.5f * flip, x, y)
            close()
        }
        canvas.drawPath(path, paint)
    }

    private fun crest(canvas: Canvas, cx: Float, y: Float, dir: Float, stroke: Paint, fill: Paint) {
        canvas.withSave {
            translate(cx, y)
            scale(1f, dir)
            for (side in listOf(-1f, 1f)) {
                val path = Path().apply {
                    moveTo(0f, 10f)
                    cubicTo(side * 10f, 18f, side * 26f, 14f, side * 30f, 6f)
                }
                drawPath(path, stroke)
                drawCircle(side * 30f, 6f + CURL * 0.6f, CURL * 0.6f, stroke)
            }
            diamond(this, 0f, 10f, ROYAL_SQUARE * 0.8f, fill)
        }
    }

    private fun diamond(canvas: Canvas, x: Float, y: Float, size: Float, paint: Paint) {
        val path = Path().apply {
            moveTo(x, y - size)
            lineTo(x + size, y)
            lineTo(x, y + size)
            lineTo(x - size, y)
            close()
        }
        canvas.drawPath(path, paint)
    }

    /** Runs [draw] once per corner with the canvas mirrored so (0, 0) is the corner and +x, +y point inwards. */
    private fun eachCorner(canvas: Canvas, outer: RectF, draw: Canvas.() -> Unit) {
        listOf(
            Triple(outer.left, outer.top, 1f to 1f),
            Triple(outer.right, outer.top, -1f to 1f),
            Triple(outer.left, outer.bottom, 1f to -1f),
            Triple(outer.right, outer.bottom, -1f to -1f),
        ).forEach { (x, y, dirs) ->
            canvas.withSave {
                translate(x, y)
                scale(dirs.first, dirs.second)
                draw()
            }
        }
    }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        this.color = color
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
}
