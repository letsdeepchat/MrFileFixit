package com.mrfilefixit.core.domain.image

import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.job.ProgressReporter
import com.mrfilefixit.core.domain.job.step
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.flatMap
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.domain.scan.asSource
import com.mrfilefixit.core.domain.security.FilenameSanitizer
import com.mrfilefixit.core.domain.security.InputLimits
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Same edit applied to many images. */
data class ImageBatchSpec(
    val operations: List<ImageOp>,
    val output: OutputSpec,
    /** Appended to each source name, e.g. "-resized". */
    val suffix: String,
    val effects: ImageEffects = ImageEffects.NONE,
    val removeMetadata: Set<MetadataGroup> = MetadataGroup.ALL,
    /** How [output]'s format is chosen for each file; tools without a format choice keep the photo's own. */
    val formatPolicy: FormatPolicy = FormatPolicy.FIXED,
)

/** Where each output's format comes from. */
enum class FormatPolicy {
    /** Always [OutputSpec.format]: the user picked it (Convert, Edit, Enhance, Background). */
    FIXED,

    /** The source's own format when this phone can write it, else [OutputSpec.format] (Resize, Crop, Rotate). */
    SOURCE,

    /** As [SOURCE], but only a format with a quality setting, so Compress can make the file smaller. */
    SOURCE_LOSSY,
}

data class BatchOutcome(
    val images: List<ProcessedImage>,
    /** Per-file failures; the batch carries on past them. */
    val failures: List<AppError>,
)

/**
 * Processes images one at a time (bounded memory) and keeps going when a single file fails, so one
 * corrupt photo does not cost the user the other 49. Fails as a whole only if every file fails.
 */
class BatchImageUseCase @Inject constructor(
    private val processor: ImageProcessor,
    private val limits: InputLimits,
) {
    suspend operator fun invoke(
        sources: List<FileRef>,
        spec: ImageBatchSpec,
        outputDir: String,
        progress: ProgressReporter,
    ): AppResult<BatchOutcome> {
        if (sources.isEmpty()) return failure(AppError.EmptyFile)
        val count = limits.checkFileCount(sources.size)
        if (count is Result.Failure) return count
        if (!processor.canEncode(spec.output.format)) {
            return failure(AppError.FeatureUnavailable(AppError.Feature.HEIC_ENCODE))
        }
        val images = mutableListOf<ProcessedImage>()
        val failures = mutableListOf<AppError>()
        sources.forEachIndexed { index, source ->
            currentCoroutineContext().ensureActive()
            val request = ImageRequest(
                source = source,
                outputDir = outputDir,
                outputBaseName = FilenameSanitizer.sanitize(source.displayName.substringBeforeLast('.') + spec.suffix),
                operations = spec.operations,
                effects = spec.effects,
                output = outputFor(source, spec),
                removeMetadata = spec.removeMetadata,
            )
            val sizeCheck = limits.checkFileSize(source.sizeBytes)
            val result = if (sizeCheck is Result.Failure) {
                sizeCheck
            } else {
                processor.process(request, ProgressReporter.NONE).flatMap { image ->
                    if (image.file.sizeBytes > 0) success(image) else failure(AppError.EmptyOutput)
                }.flatMap { image -> verifyMetadata(source, image, spec) }
            }
            when (result) {
                is Result.Success -> images += result.value
                is Result.Failure -> failures += result.error
            }
            progress.step(index, sources.size)
        }
        return if (images.isEmpty()) failure(failures.first()) else success(BatchOutcome(images, failures))
    }

    /**
     * "Remove metadata" is only reported done after the written file has been read back: a fresh read of its own
     * bytes and tags (not the source, not a cached summary) must show none of the removed groups, and with
     * everything removed no metadata block at all. Otherwise the file fails with [AppError.MetadataNotRemoved]
     * instead of being offered as clean. Other tools are passed through.
     */
    private suspend fun verifyMetadata(
        source: FileRef,
        image: ProcessedImage,
        spec: ImageBatchSpec,
    ): AppResult<ProcessedImage> {
        if (spec.output.target != EncodeTarget.Original || spec.removeMetadata.isEmpty()) return success(image)
        val after = when (val read = processor.inspectMetadata(image.file.asSource())) {
            is Result.Failure -> return read
            is Result.Success -> read.value ?: return success(image)
        }
        val before = (processor.inspectMetadata(source) as? Result.Success)?.value
        val check = MetadataCheck(before, after, spec.removeMetadata)
        if (!check.isVerifiedClean) return failure(AppError.MetadataNotRemoved)
        return success(image.copy(metadataCheck = check))
    }

    /**
     * "Remove metadata" keeps each file's own format when this phone can write it. HEIC needs a hardware encoder
     * many phones lack, so those photos come out as JPEG instead of failing. Tools that offer no format choice keep
     * the photo's own format the same way, so a format picked earlier in Convert never leaks into them.
     */
    private fun outputFor(source: FileRef, spec: ImageBatchSpec): OutputSpec {
        val output = spec.output
        val own = ImageFormat.fromMimeType(source.mimeType)
        if (output.target == EncodeTarget.Original) {
            own ?: return output
            return if (processor.canEncode(own)) output.copy(format = own) else output.copy(format = ImageFormat.JPEG)
        }
        val keep = when (spec.formatPolicy) {
            FormatPolicy.FIXED -> false
            FormatPolicy.SOURCE -> own != null
            FormatPolicy.SOURCE_LOSSY -> own?.supportsQuality == true
        }
        return if (keep && own != null && processor.canEncode(own)) output.copy(format = own) else output
    }
}
