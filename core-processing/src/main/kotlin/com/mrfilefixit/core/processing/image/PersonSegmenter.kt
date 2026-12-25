package com.mrfilefixit.core.processing.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import org.tensorflow.lite.Interpreter

/**
 * The person in a photo, as a probability per pixel, from the MediaPipe Selfie Multiclass model (Apache 2.0,
 * bundled in assets/models, see NOTICE.txt there). It runs on the phone with LiteRT; nothing is downloaded and no
 * pixel leaves the phone.
 *
 * The model sorts each pixel into background, hair, body skin, face skin, clothes or accessories. Everything but
 * background is the person, so hair, a raised hand and clothes count as much as the face, which the older single-
 * class selfie model often lost (a hand fading out, an arm missing on a busy background).
 *
 * The photo is fitted into the model's square input with padding instead of being stretched, so wide and tall
 * photos keep their proportions, and the result is read back for exactly the photo's own pixels. The interpreter
 * is created per call and closed straight after, so its memory is only held while a background is being removed.
 */
internal class PersonSegmenter @Inject constructor(@ApplicationContext private val context: Context) {

    /** Person probability 0..1 for each pixel of [input] (row-major, input.width x input.height). */
    fun personProbability(input: Bitmap): FloatArray {
        val w = input.width
        val h = input.height
        val side = max(w, h).toFloat()
        val scale = SIZE / side
        val offsetX = (side - w) / 2f * scale
        val offsetY = (side - h) / 2f * scale
        val square = createBitmap(SIZE, SIZE)
        try {
            Canvas(square).apply {
                drawColor(Color.BLACK)
                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(offsetX, offsetY)
                }
                drawBitmap(input, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            val pixels = IntArray(SIZE * SIZE)
            square.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
            val inBuffer = directFloats(SIZE * SIZE * CHANNELS)
            for (p in pixels) {
                inBuffer.putFloat(((p shr RED_SHIFT) and BYTE) / CHANNEL)
                inBuffer.putFloat(((p shr GREEN_SHIFT) and BYTE) / CHANNEL)
                inBuffer.putFloat((p and BYTE) / CHANNEL)
            }
            inBuffer.rewind()
            val outBuffer = directFloats(SIZE * SIZE * CLASSES)
            Interpreter(loadModel(), Interpreter.Options().setNumThreads(THREADS)).use { it.run(inBuffer, outBuffer) }
            outBuffer.rewind()
            val out = outBuffer.asFloatBuffer()
            // Person = 1 - P(background); class 0 is background.
            val person = FloatArray(SIZE * SIZE) { 1f - out.get(it * CLASSES) }
            return FloatArray(w * h) { i ->
                val mx = ((i % w) + HALF) * scale + offsetX - HALF
                val my = ((i / w) + HALF) * scale + offsetY - HALF
                bilinear(person, mx, my).coerceIn(0f, 1f)
            }
        } finally {
            square.recycle()
        }
    }

    private fun directFloats(count: Int): ByteBuffer =
        ByteBuffer.allocateDirect(count * FLOAT_BYTES).order(ByteOrder.nativeOrder())

    private fun bilinear(v: FloatArray, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, (SIZE - 1).toFloat())
        val fy = y.coerceIn(0f, (SIZE - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(x0 + 1, SIZE - 1)
        val y1 = min(y0 + 1, SIZE - 1)
        val dx = fx - x0
        val dy = fy - y0
        val top = v[y0 * SIZE + x0] + (v[y0 * SIZE + x1] - v[y0 * SIZE + x0]) * dx
        val bottom = v[y1 * SIZE + x0] + (v[y1 * SIZE + x1] - v[y1 * SIZE + x0]) * dx
        return top + (bottom - top) * dy
    }

    /** The bundled model, read into a direct buffer (works whether or not the asset is stored compressed). */
    private fun loadModel(): ByteBuffer = context.assets.open(MODEL).use { stream ->
        val bytes = stream.readBytes()
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
            put(bytes)
            rewind()
        }
    }

    private companion object {
        const val MODEL = "models/selfie_multiclass_256x256.tflite"
        const val SIZE = 256
        const val CHANNELS = 3
        const val CLASSES = 6
        const val FLOAT_BYTES = 4
        const val THREADS = 4
        const val HALF = 0.5f
        const val CHANNEL = 255f
        const val BYTE = 0xFF
        const val RED_SHIFT = 16
        const val GREEN_SHIFT = 8
    }
}
