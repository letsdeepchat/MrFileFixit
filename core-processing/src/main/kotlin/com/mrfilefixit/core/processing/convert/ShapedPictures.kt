package com.mrfilefixit.core.processing.convert

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import com.mrfilefixit.core.domain.document.DesignedDocument
import com.mrfilefixit.core.domain.document.DocBlock
import com.mrfilefixit.core.domain.document.DocImage
import com.mrfilefixit.core.domain.document.DocTable
import com.mrfilefixit.core.domain.document.ImageShape
import com.mrfilefixit.core.domain.document.RichDocument
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cuts [DocImage]s with a [ImageShape] other than RECT into that shape, as a PNG with transparent corners and
 * an optional ring, so the PDF, Word and PowerPoint writers all show the same round or rounded photo without
 * knowing about shapes. Rectangular pictures pass through untouched.
 */
internal object ShapedPictures {
    /** Pixels per point of the cut-out: about 220 dpi, sharp in print and small in the file. */
    private const val PX_PER_PT = 3f
    private const val MAX_SIDE_PX = 900
    private const val RING_PT = 2.5f
    private const val CORNER_SHARE = 0.12f

    /** Where a portrait photo is cut into a square: a little above the middle keeps the face in the circle. */
    private const val FACE_BIAS = 0.3f

    fun apply(document: RichDocument): RichDocument =
        if (!document.blocks.any(::hasShape)) document else document.copy(blocks = document.blocks.map(::block))

    fun apply(document: DesignedDocument): DesignedDocument = document.copy(
        body = apply(document.body),
        banner = document.banner?.let { banner ->
            banner.copy(blocks = banner.blocks.map(::block), image = banner.image?.let(::image))
        },
        side = document.side?.let { side -> side.copy(blocks = side.blocks.map(::block)) },
    )

    private fun hasShape(block: DocBlock): Boolean = when (block) {
        is DocImage -> block.shape != ImageShape.RECT
        is DocTable -> block.rows.any { row -> row.cells.any { cell -> cell.blocks.any(::hasShape) } }
        else -> false
    }

    private fun block(block: DocBlock): DocBlock = when (block) {
        is DocImage -> image(block)
        is DocTable -> block.copy(
            rows = block.rows.map { row ->
                row.copy(cells = row.cells.map { cell -> cell.copy(blocks = cell.blocks.map(::block)) })
            },
        )
        else -> block
    }

    /** The cut-out picture, or [source] itself when it is rectangular or cannot be decoded. */
    fun image(source: DocImage): DocImage {
        if (source.shape == ImageShape.RECT) return source
        val bitmap = Pictures.decode(source.bytes, source.widthPt * PX_PER_PT, source.heightPt * PX_PER_PT)
            ?: return source.withBytes(source.bytes, source.mimeType)
        try {
            val png = cut(bitmap, source)
            return source.withBytes(png, PNG)
        } finally {
            bitmap.recycle()
        }
    }

    private fun cut(bitmap: Bitmap, source: DocImage): ByteArray {
        val circle = source.shape == ImageShape.CIRCLE
        val aspect = if (circle) 1f else source.heightPt / source.widthPt.coerceAtLeast(1f)
        val widthPx = min(MAX_SIDE_PX.toFloat(), source.widthPt * PX_PER_PT).roundToInt().coerceAtLeast(1)
        val heightPx = (widthPx * aspect).roundToInt().coerceAtLeast(1)
        val out = createBitmap(widthPx, heightPx)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(coverMatrix(bitmap.width, bitmap.height, widthPx, heightPx))
        }
        val ring = source.ringArgb?.let { RING_PT * PX_PER_PT } ?: 0f
        val bounds = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        val photo = RectF(bounds).apply { inset(ring, ring) }
        val radius = min(bounds.width(), bounds.height()) * CORNER_SHARE
        if (circle) canvas.drawOval(photo, paint) else canvas.drawRoundRect(photo, radius, radius, paint)
        source.ringArgb?.let { color ->
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = ring
                this.color = color
            }
            val edge = RectF(bounds).apply { inset(ring / 2, ring / 2) }
            if (circle) canvas.drawOval(edge, stroke) else canvas.drawRoundRect(edge, radius, radius, stroke)
        }
        return try {
            Pictures.encodePng(out)
        } finally {
            out.recycle()
        }
    }

    /** Scales the source to cover the target, centred across and slightly above centre top to bottom. */
    private fun coverMatrix(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Matrix {
        val scale = max(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
        val dx = (dstW - srcW * scale) / 2
        val dy = (dstH - srcH * scale) * FACE_BIAS
        return Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
    }

    private const val PNG = "image/png"
}
