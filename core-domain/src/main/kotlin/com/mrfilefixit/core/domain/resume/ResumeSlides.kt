@file:Suppress("MagicNumber") // Slide geometry in points, named where it matters.

package com.mrfilefixit.core.domain.resume

import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocRun
import com.mrfilefixit.core.domain.document.FrameRect
import com.mrfilefixit.core.domain.document.ParagraphStyle
import com.mrfilefixit.core.domain.document.Presentation
import com.mrfilefixit.core.domain.document.Slide
import com.mrfilefixit.core.domain.document.SlideShape
import com.mrfilefixit.core.domain.document.TextAlign
import com.mrfilefixit.core.domain.document.VerticalAnchor
import com.mrfilefixit.core.domain.resume.ResumeRenderer.hasContent

/**
 * A resume as a 16:9 PowerPoint deck, for interviews and portfolio reviews: a profile slide (photo, name,
 * headline, contact and summary), then one slide per section, continued on further slides when it is long.
 *
 * Text boxes wrap at their width; the amount that fits on a slide is estimated from the font size, so long
 * sections split between paragraphs instead of running off the slide. Empty parts are left out, so even a
 * name alone makes a valid one-slide deck.
 */
object ResumeSlides {

    /** [photo] is the picture to show; the exporter may already have cut it to a circle (PNG). */
    fun render(resume: Resume, photo: ByteArray?, photoMime: String = JPEG): Presentation {
        val accent = resume.style.accentArgb
        val slides = mutableListOf(profileSlide(resume, photo, photoMime, accent))
        val sections = resume.sections.filter { it.visible && it.hasContent() && !it.kind.isText }
        val summaryOverflow = resume.sections
            .filter { it.visible && it.kind.isText && it.text.isNotBlank() }
            .drop(1) // The first text section is on the profile slide.
        (summaryOverflow + sections).forEach { section ->
            pages(
                paragraphs(section, accent),
            ).forEach { page -> slides += sectionSlide(section.title, page, accent, resume) }
        }
        return Presentation(Presentation.WIDE_WIDTH, Presentation.WIDE_HEIGHT, slides)
    }

    // region profile

    private fun profileSlide(resume: Resume, photo: ByteArray?, mime: String, accent: Int): Slide {
        val shapes = mutableListOf<SlideShape>()
        val contact = contactLines(resume.contact)
        // The coloured side panel holds the photo and contact lines. With neither, it would be an empty dark
        // block (the PDF and Word files show no sidebar then), so the name and summary use the full width instead.
        val hasPanel = photo != null || contact.isNotEmpty()
        if (hasPanel) {
            val panelFill = ResumeDesigner.shade(accent, PANEL_SHADE)
            shapes += SlideShape.Box(FrameRect(0f, 0f, PANEL_WIDTH, H), panelFill, null)
        }
        var panelY = PAD
        if (photo != null) {
            val x = (PANEL_WIDTH - PHOTO) / 2
            shapes += SlideShape.Picture(FrameRect(x, PAD + 10f, PHOTO, PHOTO), photo, mime)
            panelY = PAD + 10f + PHOTO + 24f
        }
        if (contact.isNotEmpty()) {
            shapes += SlideShape.TextBox(
                frame = FrameRect(PAD, panelY, PANEL_WIDTH - 2 * PAD, H - panelY - PAD),
                paragraphs = contact.map { line ->
                    DocParagraph(listOf(DocRun(line, colorArgb = WHITE)), ParagraphStyle(align = TextAlign.CENTER))
                },
                defaultSizePt = CONTACT_SIZE,
                wrap = true,
            )
        }
        val x = if (hasPanel) PANEL_WIDTH + PAD else PAD
        val width = W - x - PAD
        val right = mutableListOf<DocParagraph>()
        val name = resume.contact.fullName.trim()
        if (name.isNotEmpty()) {
            right += DocParagraph(listOf(DocRun(name, bold = true, sizePt = NAME_SIZE, colorArgb = accent)))
        }
        if (resume.contact.headline.isNotBlank()) {
            val headline = resume.contact.headline.trim()
            right += DocParagraph(listOf(DocRun(headline, sizePt = HEADLINE_SIZE, colorArgb = MUTED)))
        }
        val summary = resume.sections.firstOrNull { it.visible && it.kind.isText && it.text.isNotBlank() }
        if (summary != null) {
            right += DocParagraph(listOf(DocRun(" ", sizePt = GAP_SIZE)))
            val label = summary.title.trim().uppercase()
            right += DocParagraph(listOf(DocRun(label, bold = true, sizePt = LABEL_SIZE, colorArgb = accent)))
            val lines = linesFor(H - 2 * PAD - estimateHeight(right, width), BODY_SIZE)
            val budget = lines * charsPerLine(width, BODY_SIZE)
            val text = clip(summary.text.trim().replace(Regex("\\s+"), " "), budget)
            right += DocParagraph(listOf(DocRun(text, colorArgb = TEXT)))
        }
        if (right.isNotEmpty()) {
            shapes += SlideShape.TextBox(
                frame = FrameRect(x, PAD, width, H - 2 * PAD),
                paragraphs = right,
                anchor = VerticalAnchor.MIDDLE,
                defaultSizePt = BODY_SIZE,
                wrap = true,
            )
        }
        return Slide(backgroundArgb = WHITE, shapes = shapes)
    }

    private fun contactLines(contact: ContactInfo): List<String> =
        (listOf(contact.phone, contact.email, contact.location) + contact.links)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    // endregion

    // region sections

    /** A paragraph with the height it is expected to take on a slide. */
    private class Line(val paragraph: DocParagraph, val height: Float, val keepWithNext: Boolean = false)

    private fun paragraphs(section: ResumeSection, accent: Int): List<Line> {
        val out = mutableListOf<Line>()
        fun add(
            text: String,
            size: Float,
            bold: Boolean = false,
            color: Int = TEXT,
            keep: Boolean = false,
            italic: Boolean = false,
        ) {
            val p = DocParagraph(listOf(DocRun(text, bold = bold, italic = italic, sizePt = size, colorArgb = color)))
            out += Line(p, lines(text, size) * size * LINE_HEIGHT, keep)
        }
        fun gap() {
            out += Line(DocParagraph(listOf(DocRun(" ", sizePt = GAP_SIZE))), GAP_SIZE * LINE_HEIGHT)
        }
        section.text.split(Regex("\\n\\s*\\n")).map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }
            .forEach { add(it, BODY_SIZE) }
        section.entries.filter { it.hasContent() }.forEach { entry ->
            when (section.kind) {
                SectionKind.SKILLS -> {
                    val skills = ResumeEdits.skillsFromText(entry.bullets.joinToString("\n")).joinToString("  ·  ")
                    if (entry.title.isNotBlank()) {
                        add(
                            entry.title.trim(),
                            ITEM_SIZE,
                            bold = true,
                            color = accent,
                            keep = true,
                        )
                    }
                    if (skills.isNotEmpty()) add(skills, BODY_SIZE)
                }
                SectionKind.LANGUAGES -> {
                    val text = listOfNotNull(
                        entry.title.trim().takeIf { it.isNotEmpty() },
                        entry.subtitle.trim().takeIf { it.isNotEmpty() },
                        ResumeRenderer.dots(entry.rating),
                    ).joinToString("   ")
                    add(text, ITEM_SIZE)
                }
                else -> {
                    if (entry.title.isNotBlank()) add(entry.title.trim(), ITEM_SIZE, bold = true, keep = true)
                    val meta = listOf(
                        entry.subtitle,
                        entry.location,
                        entry.dates,
                    ).map { it.trim() }.filter { it.isNotEmpty() }
                    if (meta.isNotEmpty()) add(meta.joinToString("  |  "), META_SIZE, color = accent, keep = true)
                    ResumeEdits.bulletsFromText(entry.bullets.joinToString("\n")).forEach { add("•  $it", BODY_SIZE) }
                }
            }
            gap()
        }
        return out.dropLastWhile { it.paragraph.plainText.isBlank() }
    }

    /** Splits lines into slides by estimated height, never leaving a title alone at the bottom of a slide. */
    private fun pages(lines: List<Line>): List<List<DocParagraph>> {
        val available = H - CONTENT_TOP - PAD - FOOTER
        val pages = mutableListOf<MutableList<Line>>(mutableListOf())
        var used = 0f
        var i = 0
        while (i < lines.size) {
            // A run of kept-together lines and the line after them move as one group.
            var end = i
            while (end < lines.lastIndex && lines[end].keepWithNext) end++
            val group = lines.subList(i, end + 1)
            val height = group.sumOf { it.height.toDouble() }.toFloat()
            if (used + height > available && pages.last().isNotEmpty()) {
                while (pages.last().lastOrNull()?.paragraph?.plainText?.isBlank() == true) pages.last().removeAt(
                    pages.last().lastIndex,
                )
                pages += mutableListOf<Line>()
                used = 0f
            }
            if (!(pages.last().isEmpty() && group.all { it.paragraph.plainText.isBlank() })) {
                pages.last() += group
                used += height
            }
            i = end + 1
        }
        return pages.filter { it.isNotEmpty() }.map { page -> page.map { it.paragraph } }
    }

    private fun sectionSlide(title: String, paragraphs: List<DocParagraph>, accent: Int, resume: Resume): Slide {
        val shapes = mutableListOf<SlideShape>()
        shapes += SlideShape.Box(FrameRect(0f, 0f, W, BAR), accent, null)
        shapes += SlideShape.TextBox(
            frame = FrameRect(PAD, 0f, W - 2 * PAD, BAR),
            paragraphs = listOf(DocParagraph(listOf(DocRun(title.trim().uppercase(), bold = true, colorArgb = WHITE)))),
            anchor = VerticalAnchor.MIDDLE,
            defaultSizePt = TITLE_SIZE,
            wrap = true,
        )
        shapes += SlideShape.TextBox(
            frame = FrameRect(PAD, CONTENT_TOP, W - 2 * PAD, H - CONTENT_TOP - PAD - FOOTER),
            paragraphs = paragraphs,
            defaultSizePt = BODY_SIZE,
            wrap = true,
        )
        val footer = resume.contact.fullName.trim()
        val rule = FrameRect(PAD, H - FOOTER - 6f, W - 2 * PAD, 1.5f)
        shapes += SlideShape.Box(rule, ResumeRenderer.tint(accent, RULE_TINT), null)
        if (footer.isNotEmpty()) {
            shapes += SlideShape.TextBox(
                frame = FrameRect(PAD, H - FOOTER, W - 2 * PAD, FOOTER - 6f),
                paragraphs = listOf(
                    DocParagraph(listOf(DocRun(footer, colorArgb = MUTED)), ParagraphStyle(align = TextAlign.END)),
                ),
                anchor = VerticalAnchor.MIDDLE,
                defaultSizePt = FOOTER_SIZE,
                wrap = true,
            )
        }
        return Slide(backgroundArgb = WHITE, shapes = shapes)
    }

    // endregion

    // region estimates

    private fun charsPerLine(width: Float, size: Float): Int = (width / (size * CHAR_WIDTH)).toInt().coerceAtLeast(1)

    private fun lines(text: String, size: Float): Int {
        val per = charsPerLine(W - 2 * PAD, size)
        return text.split('\n').sumOf { ((it.length + per - 1) / per).coerceAtLeast(1) }
    }

    private fun linesFor(height: Float, size: Float): Int = (height / (size * LINE_HEIGHT)).toInt().coerceAtLeast(1)

    private fun estimateHeight(paragraphs: List<DocParagraph>, width: Float): Float = paragraphs.sumOf { p ->
        val size = p.runs.firstOrNull()?.sizePt ?: BODY_SIZE
        val per = charsPerLine(width, size)
        (((p.plainText.length + per - 1) / per).coerceAtLeast(1) * size * LINE_HEIGHT).toDouble()
    }.toFloat()

    private fun clip(text: String, budget: Int): String =
        if (text.length <= budget) text else text.take((budget - 1).coerceAtLeast(0)).trimEnd() + "…"

    // endregion

    private const val JPEG = "image/jpeg"
    private const val W = Presentation.WIDE_WIDTH
    private const val H = Presentation.WIDE_HEIGHT
    private const val PAD = 40f
    private const val PANEL_WIDTH = 300f
    private const val PHOTO = 170f
    private const val BAR = 72f
    private const val CONTENT_TOP = BAR + 28f
    private const val FOOTER = 28f
    private const val NAME_SIZE = 40f
    private const val HEADLINE_SIZE = 20f
    private const val LABEL_SIZE = 13f
    private const val TITLE_SIZE = 26f
    private const val ITEM_SIZE = 17f
    private const val META_SIZE = 14f
    private const val BODY_SIZE = 15f
    private const val CONTACT_SIZE = 14f
    private const val FOOTER_SIZE = 11f
    private const val GAP_SIZE = 8f
    private const val LINE_HEIGHT = 1.25f

    /** Average glyph width as a share of the font size; generous so estimates err towards fewer lines per slide. */
    private const val CHAR_WIDTH = 0.52f
    private const val PANEL_SHADE = 0.35f
    private const val RULE_TINT = 0.35f
    private const val TEXT = -0xdedede
    private const val MUTED = -0xa5a5a6
    private const val WHITE = -0x1
}
