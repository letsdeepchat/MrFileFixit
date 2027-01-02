package com.mrfilefixit.feature.player.trim

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.Clock
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.mrfilefixit.feature.player.playerExtractors
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** One file to trim, as the editor knows it. */
@OptIn(UnstableApi::class)
internal class TrimJob(
    val uri: Uri,
    /** The file's own name, with its extension. */
    val name: String,
    val range: TrimRange,
    /** The picture's format; null for music. */
    val video: Format?,
    /** The sound that is playing: of a file with several languages, this one is kept. Null when there is none. */
    val audio: Format?,
    val audioTrack: TrackSelectionOverride?,
)

/** A finished trim: the new file, its name, its type for opening it, and the phone's folder it went to. */
internal class Trimmed(val uri: Uri, val name: String, val mime: String, val directory: String)

/**
 * Saves the chosen part of a song or video as a new file, entirely on the phone. In order of preference:
 * 1. Music: the audio frames are copied as they are ([AudioCutter], and Android's own muxer for Opus).
 * 2. Video, and music in MP4 files: Media3's Transformer copies the picture and sound into a new MP4. A start between
 *    two key frames is written as an instruction to begin there, so nothing is re-encoded and the cut is exact.
 * 3. Formats an MP4 cannot hold are converted: the picture to H.264, the sound to AAC.
 *
 * The original is only ever read. The work happens in a private temporary file, which is then added to the phone's
 * media library, so a cancelled or failed trim leaves nothing behind.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal class TrimExporter(private val context: Context) {
    /** Returns the new file, or null when it could not be made. [onProgress] gets 0..1, or null while unknown. */
    suspend fun export(job: TrimJob, onProgress: (Float?) -> Unit): Trimmed? {
        val folder = File(context.cacheDir, "trim")
        val temp = File(folder, "trim_${System.nanoTime()}")
        return try {
            withContext(Dispatchers.IO) {
                folder.deleteRecursively()
                folder.mkdirs()
            }
            val extension = write(job, temp, onProgress) ?: return null
            withContext(Dispatchers.IO + NonCancellable) {
                TrimStore.save(context, temp, trimmedName(job.name, extension), video = job.video != null)
            }
        } catch (_: IOException) {
            null
        } finally {
            withContext(Dispatchers.IO + NonCancellable) { temp.delete() }
        }
    }

    /** Writes the trimmed file to [temp]; returns its extension, or null when no way worked. */
    private suspend fun write(job: TrimJob, temp: File, onProgress: (Float?) -> Unit): String? {
        if (job.video == null) {
            val extension = withContext(Dispatchers.IO) { copyAudio(job, temp) }
            if (extension != null) return extension
        }
        val videoType = job.video?.sampleMimeType
        val copies = videoType in DefaultMuxer.Factory().getSupportedSampleMimeTypes(C.TRACK_TYPE_VIDEO)
        val done = (copies && transform(job, temp, exact = true, onProgress)) ||
            transform(job, temp, exact = false, onProgress)
        return if (!done) null else if (job.video != null) "mp4" else "m4a"
    }

    private suspend fun copyAudio(job: TrimJob, temp: File): String? {
        val scope = kotlin.coroutines.coroutineContext
        val startUs = job.range.startMs * US_PER_MS
        val endUs = job.range.endMs * US_PER_MS
        val own = job.name.substringAfterLast('.', "").lowercase()
        try {
            val copied = context.contentResolver.openFileDescriptor(job.uri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel.use { source ->
                    RandomAccessFile(temp, "rw").use { target ->
                        AudioCutter.cut(source, target, startUs, endUs) { scope.ensureActive() }
                    }
                }
            } == true
            if (copied) return own.ifEmpty { null }
            temp.delete()
            val opus = job.audio?.sampleMimeType == MimeTypes.AUDIO_OPUS && own in OGG
            if (opus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (copyOpus(job, temp) { scope.ensureActive() }) return own
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Not a plain file (a cloud document, say), or a damaged one: Transformer reads it its own way.
        } catch (_: IllegalStateException) {
            // Android's Ogg reader or writer gave up; the sound is converted instead.
        } catch (_: IllegalArgumentException) {
            // The same.
        }
        temp.delete()
        return null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun copyOpus(job: TrimJob, temp: File, check: () -> Unit): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, job.uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MimeTypes.AUDIO_OPUS
            } ?: return false
            extractor.selectTrack(track)
            val output = MediaMuxer(temp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG).also { muxer = it }
            val target = output.addTrack(extractor.getTrackFormat(track))
            output.start()
            val startUs = job.range.startMs * US_PER_MS
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buffer = ByteBuffer.allocate(OPUS_PACKET)
            val info = MediaCodec.BufferInfo()
            var first = -1L
            while (extractor.sampleTime in 0 until job.range.endMs * US_PER_MS) {
                check()
                val time = extractor.sampleTime
                if (time >= startUs) {
                    if (first < 0) first = time
                    info.set(0, extractor.readSampleData(buffer, 0), time - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    output.writeSampleData(target, buffer, info)
                }
                if (!extractor.advance()) break
            }
            if (first < 0) return false
            output.stop()
            return true
        } finally {
            extractor.release()
            runCatching { muxer?.release() }
        }
    }

    private suspend fun transform(
        job: TrimJob,
        temp: File,
        exact: Boolean,
        onProgress: (Float?) -> Unit,
    ): Boolean = withContext(Dispatchers.Main) {
        temp.delete()
        val transformer = transformer(job, exact)
        val progress = launch {
            val holder = ProgressHolder()
            while (true) {
                val known = transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE
                onProgress(if (known) holder.progress / PERCENT else null)
                delay(PROGRESS_MS)
            }
        }
        try {
            suspendCancellableCoroutine { done ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) = done.resume(true)

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        android.util.Log.w(TAG, "Trim failed (copying: $exact)", exportException)
                        if (done.isActive) done.resume(false)
                    }
                })
                done.invokeOnCancellation { transformer.cancel() }
                transformer.start(composition(job, exact), temp.path)
            }
        } finally {
            progress.cancel()
        }
    }

    private fun transformer(job: TrimJob, exact: Boolean): Transformer {
        val sources = DefaultMediaSourceFactory(context, playerExtractors()).setEnableClippingInMediaPeriod(true)
        val loader = ExoPlayerAssetLoader.Factory(
            context,
            FfmpegCodec.Factory(context),
            Clock.DEFAULT,
            sources,
            { app ->
                DefaultTrackSelector(app).apply {
                    val parameters = buildUponParameters().setConstrainAudioChannelCountToDeviceCapabilities(false)
                    job.audioTrack?.let(parameters::setOverrideForType)
                    setParameters(parameters)
                }
            },
            null,
            null,
        )
        return Transformer.Builder(context)
            .setAssetLoaderFactory(loader)
            .experimentalSetMp4EditListTrimEnabled(exact)
            .apply {
                if (!keepsAudio(job)) setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (!exact && job.video != null) setVideoMimeType(MimeTypes.VIDEO_H264)
            }
            .build()
    }

    private fun composition(job: TrimJob, exact: Boolean): Composition {
        val clip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(job.range.startMs)
            .setEndPositionMs(job.range.endMs)
            .build()
        // Surround sound that has to be converted becomes stereo, which every phone's AAC encoder can write.
        val surround = !keepsAudio(job) && (job.audio?.channelCount ?: 0) > 2
        val processors = if (surround) listOf(stereo()) else emptyList()
        val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(job.uri).setClippingConfiguration(clip).build())
            // Only the sound of a music file: its cover would otherwise count as a video.
            .setRemoveVideo(job.video == null)
            .setRemoveAudio(job.video != null && job.audio == null)
            .setEffects(Effects(processors, emptyList<Effect>()))
            .build()
        val types = setOfNotNull(
            C.TRACK_TYPE_VIDEO.takeIf { job.video != null },
            C.TRACK_TYPE_AUDIO.takeIf { job.audio != null || job.video == null },
        )
        return Composition.Builder(EditedMediaItemSequence.Builder(types).addItem(item).build())
            .setHdrMode(
                if (exact) Composition.HDR_MODE_KEEP_HDR else Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL,
            )
            .build()
    }

    /** AAC and Opus go into an MP4 as they are; an .m4a holds AAC, which every other app can play. */
    private fun keepsAudio(job: TrimJob): Boolean = when (job.audio?.sampleMimeType) {
        null, MimeTypes.AUDIO_AAC -> true
        MimeTypes.AUDIO_OPUS -> job.video != null
        else -> false
    }

    private fun stereo() = ChannelMixingAudioProcessor().apply {
        for (channels in 1..MAX_CHANNELS) {
            val matrix = if (channels <= 2) {
                ChannelMixingMatrix.createForConstantGain(channels, 2)
            } else {
                ChannelMixingMatrix(channels, 2, downmix(channels))
            }
            putChannelMixingMatrix(matrix)
        }
    }

    companion object {
        private const val TAG = "TrimExporter"
        private const val US_PER_MS = 1000L
        private const val PERCENT = 100f
        private const val PROGRESS_MS = 200L
        private const val OPUS_PACKET = 1 shl 16
        private const val MAX_CHANNELS = 8
        private val OGG = setOf("opus", "ogg", "oga")

        /** "Song.mp3" -> "Song_trimmed.mp3": the original's name, so the two sort together. */
        fun trimmedName(name: String, extension: String): String {
            val base = if (name.substringAfterLast('.', "").length in 1..MAX_EXTENSION) {
                name.substringBeforeLast('.')
            } else {
                name
            }
            val safe = base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(MAX_NAME).ifBlank { "media" }
            return "${safe}_trimmed.$extension"
        }

        /**
         * How much of each channel goes into left and right: front left and right, centre, bass, then left and right
         * of each rear pair, scaled so that the loudest possible sum does not clip.
         */
        internal fun downmix(channels: Int): FloatArray {
            val weights = FloatArray(channels * 2)
            for (channel in 0 until channels) {
                val (left, right) = when (channel) {
                    0 -> 1f to 0f
                    1 -> 0f to 1f
                    2 -> HALF_POWER to HALF_POWER
                    BASS -> 0f to 0f
                    else -> if (channel % 2 == 0) HALF_POWER to 0f else 0f to HALF_POWER
                }
                weights[channel * 2] = left
                weights[channel * 2 + 1] = right
            }
            val loudest = (0..1).maxOf { side -> (0 until channels).sumOf { weights[it * 2 + side].toDouble() } }
            return FloatArray(weights.size) { (weights[it] / loudest).toFloat() }
        }

        private const val HALF_POWER = 0.7071f
        private const val BASS = 3
        private const val MAX_EXTENSION = 5
        private const val MAX_NAME = 120
    }
}
