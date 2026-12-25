package com.mrfilefixit.core.domain.image

import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.file.OutputFile
import com.mrfilefixit.core.domain.job.ProgressReporter
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.success
import com.mrfilefixit.core.domain.security.InputLimits
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** "Remove metadata" is only reported done after the written file is read back clean. */
class MetadataVerificationTest {
    private val processor = mockk<ImageProcessor>()
    private val useCase = BatchImageUseCase(processor, InputLimits.DEFAULT)
    private val source = FileRef("content://media/1", "selfie.jpg", "image/jpeg", 1000)
    private val spec =
        ImageBatchSpec(emptyList(), OutputSpec(ImageFormat.JPEG, EncodeTarget.Original), "-clean")
    private val dirty = MetadataReport(
        MetadataSummary(device = "OPPO A78 5G", takenAt = "2026:10:15 13:10:08", hasOther = true),
        tagCount = 12,
        blocks = setOf(EmbeddedBlock.EXIF),
    )

    private fun stub(after: MetadataReport) {
        every { processor.canEncode(any()) } returns true
        val output = OutputFile("/c/selfie-clean.jpg", "selfie-clean.jpg", "image/jpeg", 900)
        coEvery { processor.process(any(), any()) } returns
            success(ProcessedImage(output, ImageFormat.JPEG, null, false))
        // The written file is read through its own path, the source through its content URI.
        coEvery { processor.inspectMetadata(match { it.uri.startsWith("file://") }) } returns success(after)
        coEvery { processor.inspectMetadata(match { it.uri == source.uri }) } returns success(dirty)
    }

    @Test
    fun `a clean read-back is attached to the result with before and after counts`() = runTest {
        stub(MetadataReport.EMPTY)
        val result = useCase(listOf(source), spec, "/c", ProgressReporter.NONE)
        result as Result.Success
        val check = result.value.images.single().metadataCheck
        requireNotNull(check)
        assertTrue(check.isVerifiedClean)
        assertEquals(12, check.before?.detailCount)
        assertEquals(0, check.after.detailCount)
    }

    @Test
    fun `details left in the written file fail the file instead of claiming success`() = runTest {
        stub(dirty)
        val result = useCase(listOf(source), spec, "/c", ProgressReporter.NONE)
        assertEquals(Result.Failure(AppError.MetadataNotRemoved), result)
    }

    @Test
    fun `an XMP or IPTC block alone still counts as left behind when everything was to go`() {
        val xmpOnly = MetadataReport(MetadataSummary.NONE, 0, setOf(EmbeddedBlock.XMP))
        assertEquals(setOf(MetadataGroup.OTHER), xmpOnly.remaining(MetadataGroup.ALL))
        // Kept groups are allowed to stay when only some were removed.
        val keptDate = MetadataReport(MetadataSummary(takenAt = "2026:10:15"), 1, setOf(EmbeddedBlock.EXIF))
        assertTrue(keptDate.remaining(setOf(MetadataGroup.LOCATION, MetadataGroup.DEVICE)).isEmpty())
        assertEquals(setOf(MetadataGroup.DATE_TIME), keptDate.remaining(setOf(MetadataGroup.DATE_TIME)))
    }
}
