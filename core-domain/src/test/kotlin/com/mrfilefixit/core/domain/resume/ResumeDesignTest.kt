package com.mrfilefixit.core.domain.resume

import com.mrfilefixit.core.domain.document.DocBlock
import com.mrfilefixit.core.domain.document.DocImage
import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocTable
import com.mrfilefixit.core.domain.document.ImageShape
import com.mrfilefixit.core.domain.document.SlideShape
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class ResumeDesignTest {
    private val template = ResumeTemplates.byId(ResumeField.SOFTWARE.name)

    private fun full(design: ResumeDesign): Resume {
        var n = 0
        val resume = ResumeFactory.fromTemplate(template, "r", 0L) { "id${n++}" }
        return resume.copy(style = resume.style.copy(design = design))
    }

    @ParameterizedTest
    @EnumSource(ResumeDesign::class)
    fun `every design renders the full sample with every section's text`(design: ResumeDesign) {
        val doc = ResumeDesigner.render(full(design), template, PHOTO)
        val all = text(doc.body.blocks) + text(doc.side?.blocks.orEmpty()) + text(doc.banner?.blocks.orEmpty())
        assertTrue("Aarav Mehta".uppercase() in all.uppercase(), "name printed")
        assertTrue("Acme Technologies" in all)
        assertTrue("English" in all, "languages printed")
        assertEquals(design.twoColumn, doc.side != null, "side column only for two-column designs")
        if (design == ResumeDesign.CLASSIC) assertTrue(doc.isPlain)
        val images = images(doc.body.blocks) + images(doc.side?.blocks.orEmpty()) + listOfNotNull(doc.banner?.image)
        assertEquals(1, images.size, "the photo is placed exactly once")
    }

    @ParameterizedTest
    @EnumSource(ResumeDesign::class)
    fun `a resume with only one skill and no name still renders`(design: ResumeDesign) {
        val resume = Resume(
            id = "x",
            templateId = template.id,
            sections = listOf(
                ResumeSection(
                    "s",
                    SectionKind.SKILLS,
                    "Skills",
                    entries = listOf(ResumeEntry("e", bullets = listOf("Kotlin"))),
                ),
                ResumeSection("t", SectionKind.EXPERIENCE, "Experience", entries = listOf(ResumeEntry("empty"))),
            ),
            style = ResumeStyle(design = design),
        )
        val doc = ResumeDesigner.render(resume, template, null)
        val all = text(doc.body.blocks) + text(doc.side?.blocks.orEmpty())
        assertTrue("Kotlin" in all)
        assertFalse("Experience".uppercase() in all.uppercase(), "an empty section leaves no heading")
        assertFalse(Resume.DEFAULT_NAME in all, "no placeholder name is printed")
        assertNull(doc.banner?.image)
        // Word gets the same content as tables.
        assertTrue("Kotlin" in text(doc.toFlowDocument().blocks))
    }

    @Test
    fun `sections follow the design's columns and the user's override`() {
        val skills = ResumeSection("s", SectionKind.SKILLS, "Skills")
        val education = ResumeSection("e", SectionKind.EDUCATION, "Education")
        assertTrue(ResumeDesigner.inSide(skills, ResumeDesign.PROFESSIONAL))
        assertFalse(ResumeDesigner.inSide(education, ResumeDesign.PROFESSIONAL))
        assertTrue(ResumeDesigner.inSide(education, ResumeDesign.EXECUTIVE))
        assertFalse(ResumeDesigner.inSide(skills.copy(column = SectionColumn.MAIN), ResumeDesign.EXECUTIVE))
        assertTrue(ResumeDesigner.inSide(education.copy(column = SectionColumn.SIDE), ResumeDesign.CREATIVE))
        assertFalse(ResumeDesigner.inSide(skills, ResumeDesign.SPOTLIGHT), "one-column designs have no side")
    }

    @Test
    fun `round and rounded photos are marked for the exporter to cut`() {
        val round = ResumeDesigner.render(full(ResumeDesign.EXECUTIVE), template, PHOTO)
        assertEquals(ImageShape.CIRCLE, images(round.side?.blocks.orEmpty()).single().shape)
        val square = full(ResumeDesign.MODERN).let { it.copy(style = it.style.copy(roundPhoto = false)) }
        assertEquals(
            ImageShape.ROUNDED,
            images(ResumeDesigner.render(square, template, PHOTO).side?.blocks.orEmpty()).single().shape,
        )
    }

    @Test
    fun `language levels print as five dots`() {
        assertEquals("●●●○○", ResumeRenderer.dots(3))
        assertNull(ResumeRenderer.dots(0))
        assertEquals("●●●●●", ResumeRenderer.dots(9))
    }

    @Test
    fun `the slide deck has a profile slide and continues long sections`() {
        val resume = full(ResumeDesign.CLASSIC)
        val long = resume.sections.first { it.kind == SectionKind.EXPERIENCE }.let { section ->
            section.copy(entries = List(12) { i -> section.entries.first().copy(id = "e$i") })
        }
        val deck = ResumeSlides.render(
            resume.copy(
                sections = resume.sections.map {
                    if (it.id == long.id) long else it
                },
            ),
            PHOTO,
        )
        assertTrue(deck.slides.size > resume.sections.size, "long experience spans several slides")
        val first = deck.slides.first().shapes
        assertNotNull(first.filterIsInstance<SlideShape.Picture>().singleOrNull(), "photo on the profile slide")
        assertTrue(deck.slides.flatMap { it.shapes }.filterIsInstance<SlideShape.TextBox>().all { it.wrap })
        val empty = ResumeSlides.render(Resume("e", template.id), null)
        assertEquals(1, empty.slides.size, "an empty resume is still a valid one-slide deck")
    }

    @Test
    fun `a name-only deck has no empty side panel`() {
        val nameOnly = Resume("n", template.id, contact = ContactInfo(fullName = "Asha Verma"))
        val shapes = ResumeSlides.render(nameOnly, null).slides.single().shapes
        assertTrue(shapes.none { it is SlideShape.Box }, "no dark sidebar without photo or contact")
        val withPhone = nameOnly.copy(contact = nameOnly.contact.copy(phone = "98765 43210"))
        val panel = ResumeSlides.render(withPhone, null).slides.single().shapes
        assertEquals(1, panel.count { it is SlideShape.Box }, "contact lines still get the side panel")
    }

    @Test
    fun `old drafts without a design keep the classic look`() {
        val json = """{"id":"a","templateId":"SOFTWARE"}"""
        assertEquals(ResumeDesign.CLASSIC, ResumeJson.decode(json)?.style?.design)
    }

    companion object {
        private val PHOTO = byteArrayOf(1, 2, 3)

        fun text(blocks: List<DocBlock>): String = blocks.joinToString("\n") { block ->
            when (block) {
                is DocParagraph -> block.plainText
                is DocTable -> text(block.rows.flatMap { r -> r.cells.flatMap { it.blocks } })
                else -> ""
            }
        }

        fun images(blocks: List<DocBlock>): List<DocImage> = blocks.flatMap { block ->
            when (block) {
                is DocImage -> listOf(block)
                is DocTable -> images(block.rows.flatMap { r -> r.cells.flatMap { it.blocks } })
                else -> emptyList()
            }
        }
    }
}
