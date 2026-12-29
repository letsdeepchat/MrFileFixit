package com.mrfilefixit.core.processing.convert

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import com.mrfilefixit.core.domain.document.RichDocument
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * The page frame of a designed document (biodata borders with their corner ornaments) as a transparent PNG the
 * size of the page, drawn by the same [PageBorderPainter] as the PDF. The Word writer puts it behind the text, so
 * the .docx shows the same frame as the PDF. The page colour is left out: Word paints that itself.
 */
internal object PageArt {
    /** Pixels per point: 3 gives about 216 dpi, sharp enough to print. */
    private const val SCALE = 3f
    private const val PNG_QUALITY = 100

    fun png(document: RichDocument): ByteArray? {
        val decoration = document.decoration ?: return null
        val widthPt = document.page.widthPt
        val heightPt = document.page.heightPt
        val bitmap = createBitmap((widthPt * SCALE).roundToInt(), (heightPt * SCALE).roundToInt())
        return try {
            val canvas = Canvas(bitmap).apply { scale(SCALE, SCALE) }
            PageBorderPainter.draw(canvas, decoration.copy(backgroundArgb = null), widthPt, heightPt)
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
