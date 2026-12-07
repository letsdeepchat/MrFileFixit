package com.mrfilefixit.core.ui.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small in-memory thumbnail cache (1/8 of the heap). Keys include the requested size so a list and a
 * detail pane can share it. Decoding is sampled and bounded; full-resolution bitmaps are never created.
 */
object ThumbnailCache {
    private const val HEAP_FRACTION = 8
    private const val KIB = 1024
    private const val MAX_SOURCE_SIDE = 16_384

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / KIB / HEAP_FRACTION).toInt(),
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount / KIB
    }

    fun get(uri: String, sizePx: Int, pdf: Boolean = false): Bitmap? = cache.get(key(uri, sizePx, pdf))

    fun clear() = cache.evictAll()

    /** [pdf] renders the first page with [PdfRenderer] (one page, at thumbnail size). */
    suspend fun load(context: Context, uri: String, sizePx: Int, pdf: Boolean = false): Bitmap? {
        get(uri, sizePx, pdf)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            if (pdf) renderFirstPage(context, uri.toUri(), sizePx) else decode(context, uri.toUri(), sizePx)
        } ?: return null
        cache.put(key(uri, sizePx, pdf), bitmap)
        return bitmap
    }

    private fun key(uri: String, sizePx: Int, pdf: Boolean) = "${if (pdf) "pdf" else "img"}|$sizePx|$uri"

    /**
     * Callers only ask for this after the PDF passed the input limits and is known not to be encrypted.
     * Damaged or protected files still fail safely: PdfRenderer throws and we show the placeholder.
     */
    private fun renderFirstPage(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val resolver = context.contentResolver
        return try {
            val descriptor = resolver.openFileDescriptor(uri, "r") ?: return null
            try {
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount == 0) null else renderer.openPage(0).use { it.toBitmap(sizePx) }
                }
            } finally {
                descriptor.close()
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun PdfRenderer.Page.toBitmap(sizePx: Int): Bitmap {
        val scale = sizePx.toFloat() / maxOf(width, height)
        val bitmap = createBitmap(
            (width * scale).toInt().coerceAtLeast(1),
            (height * scale).toInt().coerceAtLeast(1),
        )
        bitmap.eraseColor(Color.WHITE)
        render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    /**
     * The whole picture, upright and in its true shape, with its longer side near [sizePx]. Not
     * `ContentResolver.loadThumbnail`: some providers (the photo picker among them) return a centre-cropped square,
     * which put Erase object strokes and crop frames in the wrong place.
     */
    @Suppress("ReturnCount")
    private fun decode(context: Context, uri: Uri, sizePx: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, uri, sizePx)
        } else {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth !in 1..MAX_SOURCE_SIDE || bounds.outHeight !in 1..MAX_SOURCE_SIDE) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded =
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
            val rotation = resolver.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
            if (rotation == 0) {
                decoded
            } else {
                Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    Matrix().apply {
                        postRotate(rotation.toFloat())
                    },
                    true,
                )
                    .also { if (it !== decoded) decoded.recycle() }
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** ImageDecoder applies the EXIF orientation itself and decodes HEIC; the sample keeps memory small. */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(w in 1..MAX_SOURCE_SIDE && h in 1..MAX_SOURCE_SIDE) { "Image too large to preview" }
            var sample = 1
            while (maxOf(w, h) / (sample * 2) >= sizePx) sample *= 2
            decoder.setTargetSampleSize(sample)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
}

@Composable
fun Thumbnail(
    uri: String,
    contentDescription: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    pdf: Boolean = false,
) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val image: ImageBitmap? by produceState(ThumbnailCache.get(uri, sizePx, pdf)?.asImageBitmap(), uri, sizePx, pdf) {
        value = ThumbnailCache.load(context, uri, sizePx, pdf)?.asImageBitmap()
    }
    Box(modifier.size(size)) {
        val loaded = image
        if (loaded != null) {
            Image(loaded, contentDescription, Modifier.size(size), contentScale = contentScale)
        } else {
            Surface(Modifier.size(size), color = MaterialTheme.colorScheme.surfaceVariant) {}
        }
    }
}
