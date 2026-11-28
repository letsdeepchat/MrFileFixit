package com.mrfilefixit.feature.image.work

import com.mrfilefixit.core.domain.file.FileRef
import com.mrfilefixit.core.domain.image.EncodeTarget
import com.mrfilefixit.core.domain.image.FormatPolicy
import com.mrfilefixit.core.domain.image.ImageBatchSpec
import com.mrfilefixit.core.domain.image.ImageEffects
import com.mrfilefixit.core.domain.image.ImageFilter
import com.mrfilefixit.core.domain.image.ImageFormat
import com.mrfilefixit.core.domain.image.MetadataGroup
import com.mrfilefixit.core.domain.image.NaturalEnhance
import com.mrfilefixit.core.domain.image.OutputSpec
import com.mrfilefixit.core.domain.image.PhotoStamp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class BatchSpecSerializationTest {
    private val sources = listOf(FileRef("content://a", "a.jpg", "image/jpeg", 10))

    @Test
    fun `effects survive the trip through the job file`() {
        val spec = ImageBatchSpec(
            operations = emptyList(),
            output = OutputSpec(ImageFormat.PNG, EncodeTarget.Quality(80)),
            suffix = "-edited",
            effects = ImageEffects(
                filter = ImageFilter.DOCUMENT,
                stamp = PhotoStamp(listOf("Name", "25-10-2026")),
                enhance = NaturalEnhance(0.6f, 2),
            ),
        )
        val (decodedSources, decoded) = BatchSpecSerialization.decode(BatchSpecSerialization.encode(sources, spec))
        assertEquals(sources, decodedSources)
        assertEquals(spec.effects, decoded.effects)
    }

    @Test
    fun `jobs without effects stay as they were`() {
        val spec = ImageBatchSpec(emptyList(), OutputSpec(ImageFormat.JPEG, EncodeTarget.Quality(80)), "")
        val text = BatchSpecSerialization.encode(sources, spec)
        assertFalse(text.contains("effects"))
        val old = """{"sources":[{"uri":"content://a","name":"a.jpg","mime":"image/jpeg","size":10}],""" +
            """"ops":[],"format":"JPEG","quality":80,"suffix":""}"""
        assertEquals(ImageEffects.NONE, BatchSpecSerialization.decode(old).second.effects)
    }

    @Test
    fun `the metadata choice survives the trip and old jobs remove everything`() {
        val spec = ImageBatchSpec(
            emptyList(),
            OutputSpec(ImageFormat.JPEG, EncodeTarget.Original),
            "-clean",
            removeMetadata = setOf(MetadataGroup.DEVICE, MetadataGroup.LOCATION),
        )
        val decoded = BatchSpecSerialization.decode(BatchSpecSerialization.encode(sources, spec)).second
        assertEquals(spec.removeMetadata, decoded.removeMetadata)
        val all = spec.copy(removeMetadata = MetadataGroup.ALL)
        val text = BatchSpecSerialization.encode(sources, all)
        assertFalse(text.contains("removeMetadata"))
        assertEquals(MetadataGroup.ALL, BatchSpecSerialization.decode(text).second.removeMetadata)
    }

    @Test
    fun `format policy and exam size flags survive the trip`() {
        val spec = ImageBatchSpec(
            emptyList(),
            OutputSpec(ImageFormat.JPEG, EncodeTarget.SizeRange(10_000, 50_000, allowPadding = true)),
            "-resized",
            formatPolicy = FormatPolicy.SOURCE,
        )
        val decoded = BatchSpecSerialization.decode(BatchSpecSerialization.encode(sources, spec)).second
        assertEquals(FormatPolicy.SOURCE, decoded.formatPolicy)
        assertEquals(spec.output.target, decoded.output.target)
        val old = """{"sources":[{"uri":"content://a","name":"a.jpg","mime":"image/jpeg","size":10}],""" +
            """"ops":[],"format":"JPEG","maxBytes":5000,"suffix":""}"""
        val oldSpec = BatchSpecSerialization.decode(old).second
        assertEquals(FormatPolicy.FIXED, oldSpec.formatPolicy)
        assertEquals(EncodeTarget.SizeRange(0, 5000, allowDownscale = true), oldSpec.output.target)
    }
}
