package com.mrfilefixit.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.mrfilefixit.core.ui.theme.BrandLight
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * The picture for the notification, the lock screen and the mini-player: the cover inside the file, else a frame of
 * the video, else the app's own gradient with a note. Everything is decoded small and off the main thread.
 */
@OptIn(UnstableApi::class)
internal class ArtworkLoader(private val context: Context) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = load { decode(data) }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = load { fromFile(context, uri) }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> =
        load { fromMetadata(context, metadata) }

    private fun load(work: () -> Bitmap?): ListenableFuture<Bitmap> =
        EXECUTOR.submit(Callable { runCatching(work).getOrNull() ?: placeholder(context) })

    companion object {
        const val SIZE = 320
        private val EXECUTOR = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

        /** The file's cover or a frame of it, or null when it has neither. Slow: call it off the main thread. */
        fun fromMetadata(context: Context, metadata: MediaMetadata): Bitmap? =
            metadata.artworkData?.let(::decode) ?: metadata.artworkUri?.let { fromFile(context, it) }

        private fun decode(data: ByteArray): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
            return BitmapFactory.decodeByteArray(
                data,
                0,
                data.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }

        private fun fromFile(context: Context, uri: Uri): Bitmap? {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                retriever.embeddedPicture?.let(::decode) ?: retriever.smallFrame(FRAME_US, SIZE)
            } catch (_: RuntimeException) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun placeholder(context: Context): Bitmap {
            val bitmap = createBitmap(SIZE, SIZE)
            val canvas = Canvas(bitmap)
            val size = SIZE.toFloat()
            val (from, to) = BrandLight.buttonStops.map { it.toArgb() }
            val paint = Paint().apply { shader = LinearGradient(0f, 0f, size, size, from, to, Shader.TileMode.CLAMP) }
            canvas.drawRect(0f, 0f, size, size, paint)
            ContextCompat.getDrawable(context, R.drawable.player_note)?.run {
                setBounds(SIZE / QUARTER, SIZE / QUARTER, SIZE - SIZE / QUARTER, SIZE - SIZE / QUARTER)
                draw(canvas)
            }
            return bitmap
        }

        private const val FRAME_US = 1_000_000L
        private const val QUARTER = 4
    }
}

/** The frame nearest [timeUs], no larger than [side] on its short side where Android can scale while decoding. */
internal fun MediaMetadataRetriever.smallFrame(timeUs: Long, side: Int, exact: Boolean = false): Bitmap? {
    val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
    val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
    val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
    val scale = (side.toFloat() / minOf(width, height).coerceAtLeast(1)).coerceAtMost(1f)
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
        val w = (width * scale).toInt().coerceAtLeast(1)
        val h = (height * scale).toInt().coerceAtLeast(1)
        getScaledFrameAtTime(timeUs, option, w, h)
    } else {
        getFrameAtTime(timeUs, option)
    }
}
