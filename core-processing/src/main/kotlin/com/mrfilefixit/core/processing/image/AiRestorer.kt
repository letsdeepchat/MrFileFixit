package com.mrfilefixit.core.processing.image

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.mrfilefixit.core.domain.image.enhance.AiRestoreMath
import com.mrfilefixit.core.domain.image.enhance.AiRestoreMath.SCALE
import com.mrfilefixit.core.domain.image.enhance.AiRestoreMath.TILE
import com.mrfilefixit.core.domain.image.enhance.LanczosResampler
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.ensureActive
import org.tensorflow.lite.Interpreter

/**
 * AI restore for Enhance's Pixel clarity: Real-ESRGAN general x4v3 (BSD-3-Clause, bundled in assets/models, see
 * NOTICE.txt there) run on the phone with LiteRT. Nothing is downloaded and no pixel leaves the phone.
 *
 * The picture is shrunk to the size its real detail fits in ([AiRestoreMath.aiLongSide]), the model rebuilds it four
 * times larger tile by tile, and [AiRestoreMath.combine] adds back the original's own fine detail and mixes by the
 * strength slider. The interpreter is created per job and closed straight after. The last model result is kept
 * while it is small, so moving the strength slider in the live preview does not run the model again.
 */
@Singleton
internal class AiRestorer @Inject constructor(@ApplicationContext private val context: Context) {
    private class Cached(val key: Long, val width: Int, val height: Int, val pixels: IntArray)

    @Volatile
    private var cached: Cached? = null

    /**
     * Restores [out] in place (its size is the output size), using [source] as the picture to restore; they may be
     * the same bitmap. [progress] gets 0..1 while the model runs.
     */
    suspend fun restore(source: Bitmap, out: Bitmap, strength: Float, progress: (Float) -> Unit) {
        val sample = scaledPixels(source, AiRestoreMath.SAMPLE_SIDE)
        val sourceLong = max(source.width, source.height)
        val side = AiRestoreMath.aiLongSide(sample.pixels, sample.width, sample.height, sourceLong)
        val coring = AiRestoreMath.detailCoring(
            AiRestoreMath.noiseSigma(sample.pixels, sample.width, sample.height),
        )
        val small = scaledPixels(source, side)
        coroutineContext.ensureActive()
        val ai = upscale(small, progress)
        val width = out.width
        val height = out.height
        val aiRows = Enlarger(ai.pixels, ai.width, ai.height, width, height)
        val lowRows = Enlarger(small.pixels, small.width, small.height, width, height)
        val radius = AiRestoreMath.haloRadius(max(width, height), side)
        // The original rows just above the band: the band above has already been overwritten in [out].
        var above = IntArray(0)
        var top = 0
        while (top < height) {
            coroutineContext.ensureActive()
            val bottom = min(height, top + BAND)
            val rows = bottom - top
            val count = rows * width
            val belowRows = min(radius, height - bottom)
            val aboveRows = above.size / width
            val context = IntArray((aboveRows + rows + belowRows) * width)
            above.copyInto(context)
            out.getPixels(context, aboveRows * width, width, 0, top, width, rows + belowRows)
            val range = AiRestoreMath.LocalRange(context, width, aboveRows + rows + belowRows, radius, aboveRows, rows)
            val band = context.copyOfRange(aboveRows * width, aboveRows * width + count)
            val keep = min(radius, aboveRows + rows)
            above = context.copyOfRange((aboveRows + rows - keep) * width, (aboveRows + rows) * width)
            AiRestoreMath.combine(
                band,
                aiRows.rows(top, bottom),
                lowRows.rows(top, bottom),
                0,
                count,
                strength,
                coring,
                range,
            )
            out.setPixels(band, 0, width, 0, top, width, rows)
            top = bottom
        }
    }

    private class Pixels(val pixels: IntArray, val width: Int, val height: Int)

    /**
     * [bitmap] with its long side at most [side], as Lanczos-resampled pixels. A large photo is first halved with
     * filtered bitmap scaling (each halving averages 2 x 2 pixels) until it is under twice [side], so its full-size
     * pixels are never copied into an array.
     */
    private fun scaledPixels(bitmap: Bitmap, side: Int): Pixels {
        var current = bitmap
        while (max(current.width, current.height) > 2 * side) {
            val half = current.scale(max(1, current.width / 2), max(1, current.height / 2))
            if (current !== bitmap) current.recycle()
            current = half
        }
        val pixels = IntArray(current.width * current.height)
        current.getPixels(pixels, 0, current.width, 0, 0, current.width, current.height)
        val w0 = current.width
        val h0 = current.height
        if (current !== bitmap) current.recycle()
        if (max(w0, h0) <= side) return Pixels(pixels, w0, h0)
        val (w, h) = AiRestoreMath.fit(w0, h0, side)
        return Pixels(LanczosResampler(w0, h0, w, h).resize(pixels), w, h)
    }

    /** Enlarges a small picture to the output size: Lanczos when shrinking or small, smooth bitmap scaling else. */
    private class Enlarger(pixels: IntArray, srcW: Int, srcH: Int, private val width: Int, height: Int) {
        private val resampler = LanczosResampler(srcW, srcH, width, height).takeIf {
            width.toLong() * srcH <= MAX_LANCZOS_BUFFER
        }
        private val horizontal = resampler?.horizontal(pixels)
        private val bitmap: Bitmap? = if (resampler == null) {
            val small = createBitmap(srcW, srcH).apply { setPixels(pixels, 0, srcW, 0, 0, srcW, srcH) }
            small.scale(width, height).also { if (it !== small) small.recycle() }
        } else {
            null
        }

        fun rows(top: Int, bottom: Int): IntArray {
            horizontal?.let { h -> return checkNotNull(resampler).vertical(h, top, bottom) }
            val out = IntArray(width * (bottom - top))
            val source = checkNotNull(bitmap)
            source.getPixels(out, 0, width, 0, top, width, bottom - top)
            if (bottom == source.height) source.recycle()
            return out
        }
    }

    /** The model's 4x result for [small], from the cache when it is the same picture as last time. */
    private suspend fun upscale(small: Pixels, progress: (Float) -> Unit): Pixels {
        val key = AiRestoreMath.fingerprint(small.pixels, small.width, small.height)
        cached?.takeIf { it.key == key }?.let { return Pixels(it.pixels, it.width, it.height) }
        val result = runModel(small, progress)
        cached = if (result.pixels.size <= MAX_CACHED_PIXELS) {
            Cached(key, result.width, result.height, result.pixels)
        } else {
            null
        }
        return result
    }

    private suspend fun runModel(small: Pixels, progress: (Float) -> Unit): Pixels {
        val outW = small.width * SCALE
        val outH = small.height * SCALE
        val out = IntArray(outW * outH)
        val tiles = AiRestoreMath.tiles(small.width, small.height)
        val input = directFloats(TILE * TILE * CHANNELS)
        val output = directFloats(TILE * SCALE * TILE * SCALE * CHANNELS)
        Interpreter(loadModel(), Interpreter.Options().setNumThreads(THREADS)).use { interpreter ->
            tiles.forEachIndexed { index, tile ->
                coroutineContext.ensureActive()
                fillTile(small, tile, input)
                output.rewind()
                interpreter.run(input, output)
                readTile(output, tile, out, outW)
                progress((index + 1f) / tiles.size)
            }
        }
        return Pixels(out, outW, outH)
    }

    /** Copies the tile's window into [input] as RGB floats 0..1, repeating edge pixels past the picture. */
    private fun fillTile(small: Pixels, tile: AiRestoreMath.Tile, input: ByteBuffer) {
        input.rewind()
        for (ty in 0 until TILE) {
            val y = min(tile.readY + ty, small.height - 1)
            for (tx in 0 until TILE) {
                val p = small.pixels[y * small.width + min(tile.readX + tx, small.width - 1)]
                input.putFloat(((p shr RED_SHIFT) and BYTE) / CHANNEL)
                input.putFloat(((p shr GREEN_SHIFT) and BYTE) / CHANNEL)
                input.putFloat((p and BYTE) / CHANNEL)
            }
        }
        input.rewind()
    }

    /** Writes the kept part of a tile's result into [out] (opaque ARGB, `outW` wide). */
    private fun readTile(output: ByteBuffer, tile: AiRestoreMath.Tile, out: IntArray, outW: Int) {
        output.rewind()
        val floats = output.asFloatBuffer()
        val side = TILE * SCALE
        val x0 = (tile.keepX - tile.readX) * SCALE
        val y0 = (tile.keepY - tile.readY) * SCALE
        for (dy in 0 until tile.keepH * SCALE) {
            val row = (y0 + dy) * side
            val outRow = (tile.keepY * SCALE + dy) * outW + tile.keepX * SCALE
            for (dx in 0 until tile.keepW * SCALE) {
                val at = (row + x0 + dx) * CHANNELS
                out[outRow + dx] = OPAQUE or
                    (channel(floats.get(at)) shl RED_SHIFT) or
                    (channel(floats.get(at + 1)) shl GREEN_SHIFT) or
                    channel(floats.get(at + 2))
            }
        }
    }

    private fun channel(v: Float): Int = (v * CHANNEL + HALF).toInt().coerceIn(0, BYTE)

    private fun directFloats(count: Int): ByteBuffer =
        ByteBuffer.allocateDirect(count * FLOAT_BYTES).order(ByteOrder.nativeOrder())

    /** The bundled model, read into a direct buffer (works whether or not the asset is stored compressed). */
    private fun loadModel(): ByteBuffer = context.assets.open(MODEL).use { stream ->
        val bytes = stream.readBytes()
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
            put(bytes)
            rewind()
        }
    }

    private companion object {
        const val MODEL = "models/realesr_general_x4v3_fp16.tflite"
        const val BAND = 256
        const val CHANNELS = 3
        const val FLOAT_BYTES = 4
        const val THREADS = 4
        const val HALF = 0.5f
        const val CHANNEL = 255f
        const val BYTE = 0xFF
        const val RED_SHIFT = 16
        const val GREEN_SHIFT = 8
        const val OPAQUE = -0x1000000

        /** Largest model result kept for the next run (2048 x 2048, 16 MB). */
        const val MAX_CACHED_PIXELS = 2048 * 2048

        /** Largest Lanczos horizontal buffer (pixels) before enlarging falls back to smooth bitmap scaling. */
        const val MAX_LANCZOS_BUFFER = 8_000_000L
    }
}
