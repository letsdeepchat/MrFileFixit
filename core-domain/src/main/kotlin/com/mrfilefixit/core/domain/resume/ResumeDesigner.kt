package com.mrfilefixit.core.domain.resume

import com.mrfilefixit.core.domain.document.Banner
import com.mrfilefixit.core.domain.document.ColumnSide
import com.mrfilefixit.core.domain.document.DesignedDocument
import com.mrfilefixit.core.domain.document.DocBlock
import com.mrfilefixit.core.domain.document.DocImage
import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocRun
import com.mrfilefixit.core.domain.document.ImageShape
import com.mrfilefixit.core.domain.document.ListKind
import com.mrfilefixit.core.domain.document.PageSetup
import com.mrfilefixit.core.domain.document.ParagraphStyle
import com.mrfilefixit.core.domain.document.RichDocument
import com.mrfilefixit.core.domain.document.SideColumn
import com.mrfilefixit.core.domain.document.TextAlign
import com.mrfilefixit.core.domain.resume.ResumeRenderer.hasContent

/**
 * Lays a [Resume] out in its [ResumeStyle.design]. CLASSIC is [ResumeRenderer]'s single column; the other
 * designs add a banner, a side column, a round photo and colour, while keeping every word real, selectable text.
 *
 * Nothing is required: each piece (name, headline, contact line, photo, any section or entry) appears only when
 * it has text, so a resume with just a name and one skill still exports cleanly.
 */
object ResumeDesigner {

    fun render(resume: Resume, template: ResumeTemplate, photoJpeg: ByteArray? = null): DesignedDocument {
        val design = resume.style.design
        if (design == ResumeDesign.CLASSIC) {
            return DesignedDocument(ResumeRenderer.render(resume, template, photoJpeg))
        }
        val style = resume.style
        val body = style.bodySizePt.coerceIn(ResumeStyle.MIN_BODY_SIZE, ResumeStyle.MAX_BODY_SIZE)
        val look = Look.of(design, style.accentArgb, body)
        val photo = photoJpeg?.let { photo(it, design, style.roundPhoto, look) }
        val sections = resume.sections.filter { it.visible && it.hasContent() }
        val (sideSections, mainSections) = sections.partition { look.side != null && inSide(it, design) }

        val main = mutableListOf<DocBlock>()
        val headerBlocks = header(resume.contact, look)
        val banner = banner(design, headerBlocks, photo, look)
        if (banner == null) main += headerBlocks
        mainSections.forEach { main += section(it, look, inSide = false) }

        val side = look.side?.let { spec ->
            val blocks = mutableListOf<DocBlock>()
            // Sidebar designs carry the photo at the top of the side column.
            if (banner == null && photo != null) blocks += photo
            sideSections.forEach { blocks += section(it, look, inSide = true) }
            SideColumn(
                blocks = blocks,
                position = spec.position,
                widthFraction = spec.width,
                fillArgb = spec.fill,
                paddingPt = if (spec.fill == null) 0f else SideColumn.DEFAULT_PADDING,
            )
        }
        // A design with a side column but nothing to put in it falls back to one full-width column.
        val usedSide = side?.takeIf { it.blocks.isNotEmpty() }
        if (side != null && usedSide == null && banner == null && photo != null) main.add(0, photo)

        val document = RichDocument(
            blocks = main,
            page = PageSetup(
                widthPt = style.paper.widthPt,
                heightPt = style.paper.heightPt,
                marginTopPt = MARGIN,
                marginBottomPt = MARGIN,
                marginStartPt = MARGIN,
                marginEndPt = MARGIN,
            ),
            defaultFont = style.font.family,
            baseSizePt = body,
            textColor = TEXT,
            title = resume.displayName,
            author = resume.contact.fullName,
            appData = ResumeJson.encode(resume),
        )
        return DesignedDocument(document, banner, usedSide)
    }

    /** Whether [section] goes in the side column of a two-column [design]. */
    fun inSide(section: ResumeSection, design: ResumeDesign): Boolean {
        if (!design.twoColumn) return false
        return when (section.column) {
            SectionColumn.MAIN -> false
            SectionColumn.SIDE -> true
            SectionColumn.AUTO ->
                section.kind in SIDE_KINDS ||
                    (section.kind == SectionKind.EDUCATION && design in EDUCATION_IN_SIDE)
        }
    }

    // region look

    private class SideSpec(val position: ColumnSide, val width: Float, val fill: Int?)

    /** Colours and type for one design and accent. */
    private class Look(
        val design: ResumeDesign,
        val accent: Int,
        val body: Float,
        val side: SideSpec?,
        val bannerFill: Int?,
        /** Text colour inside the side column and the banner. */
        val sideText: Int,
        val sideMuted: Int,
        val sideHeading: Int,
        val bannerText: Int,
        val bannerMuted: Int,
    ) {
        companion object {
            fun of(design: ResumeDesign, accent: Int, body: Float): Look {
                val dark = shade(accent, EXECUTIVE_SHADE)
                val side = when (design) {
                    ResumeDesign.EXECUTIVE -> SideSpec(ColumnSide.END, EXECUTIVE_WIDTH, dark)
                    ResumeDesign.MODERN -> SideSpec(ColumnSide.START, MODERN_WIDTH, accent)
                    ResumeDesign.PROFESSIONAL -> SideSpec(ColumnSide.END, LIGHT_WIDTH, null)
                    ResumeDesign.CREATIVE -> SideSpec(ColumnSide.END, LIGHT_WIDTH, ResumeRenderer.tint(accent, SOFT))
                    else -> null
                }
                val sideOnDark = side?.fill?.let(::isDark) == true
                val bannerFill = if (design == ResumeDesign.SPOTLIGHT) accent else null
                val bannerOnDark = bannerFill?.let(::isDark) == true
                return Look(
                    design = design,
                    accent = accent,
                    body = body,
                    side = side,
                    bannerFill = bannerFill,
                    sideText = if (sideOnDark) WHITE else TEXT,
                    sideMuted = if (sideOnDark) ON_DARK_MUTED else MUTED,
                    sideHeading = when {
                        sideOnDark -> WHITE
                        design == ResumeDesign.PROFESSIONAL -> TEXT
                        else -> accent
                    },
                    bannerText = if (bannerOnDark) WHITE else TEXT,
                    bannerMuted = if (bannerOnDark) ON_DARK_MUTED else MUTED,
                )
            }
        }
    }

    /** The header as a banner, for the designs that have one; null when the header stays in the page flow. */
    private fun banner(design: ResumeDesign, headerBlocks: List<DocBlock>, photo: DocImage?, look: Look): Banner? =
        when (design) {
            ResumeDesign.PROFESSIONAL, ResumeDesign.CREATIVE, ResumeDesign.SPOTLIGHT ->
                if (headerBlocks.isEmpty() && photo == null) {
                    null
                } else {
                    Banner(
                        blocks = headerBlocks,
                        fillArgb = look.bannerFill,
                        image = photo,
                        imageSide = if (design == ResumeDesign.SPOTLIGHT) ColumnSide.START else ColumnSide.END,
                        paddingPt = if (look.bannerFill == null) BANNER_PAD_PLAIN else BANNER_PAD_FILLED,
                    )
                }
            // Minimal keeps its header in the page flow; with a photo the header becomes a plain banner beside it.
            ResumeDesign.MINIMAL -> photo?.let {
                Banner(headerBlocks, fillArgb = null, image = it, paddingPt = BANNER_PAD_PLAIN)
            }
            else -> null
        }
    private fun photo(bytes: ByteArray, design: ResumeDesign, round: Boolean, look: Look): DocImage {
        val ring = when {
            design == ResumeDesign.SPOTLIGHT -> WHITE
            design == ResumeDesign.CREATIVE -> look.accent
            look.side?.fill != null && design == ResumeDesign.EXECUTIVE -> WHITE
            else -> null
        }
        val width = if (design == ResumeDesign.SPOTLIGHT || look.side == null) BANNER_PHOTO else SIDE_PHOTO
        return if (round) {
            DocImage(bytes, JPEG, width, width, TextAlign.CENTER, ImageShape.CIRCLE, ring)
        } else {
            DocImage(bytes, JPEG, width, width * PHOTO_ASPECT, TextAlign.CENTER, ImageShape.ROUNDED, ring)
        }
    }

    // endregion

    // region header

    private fun header(contact: ContactInfo, look: Look): List<DocBlock> {
        val onFill = look.design == ResumeDesign.SPOTLIGHT
        val text = if (onFill) look.bannerText else TEXT
        val muted = if (onFill) look.bannerMuted else MUTED
        val nameColor = when (look.design) {
            ResumeDesign.SPOTLIGHT -> look.bannerText
            ResumeDesign.PROFESSIONAL, ResumeDesign.MINIMAL -> TEXT
            else -> look.accent
        }
        val headlineColor = when (look.design) {
            ResumeDesign.SPOTLIGHT -> look.bannerText
            ResumeDesign.MINIMAL -> MUTED
            else -> look.accent
        }
        val blocks = mutableListOf<DocBlock>()
        val name = contact.fullName.trim()
        if (name.isNotEmpty()) {
            val display = if (look.design == ResumeDesign.MINIMAL) name else name.uppercase()
            blocks += DocParagraph(
                listOf(DocRun(display, bold = true, sizePt = nameSize(look), colorArgb = nameColor)),
                ParagraphStyle(
                    heading = 1,
                    spaceAfterPt = 2f,
                    lineSpacing = 1f,
                    bottomBorderArgb = if (look.design == ResumeDesign.MINIMAL) RULE_GREY else null,
                ),
            )
        }
        if (contact.headline.isNotBlank()) {
            blocks += DocParagraph(
                listOf(DocRun(contact.headline.trim(), sizePt = look.body * HEADLINE_SCALE, colorArgb = headlineColor)),
                ParagraphStyle(spaceBeforePt = if (look.design == ResumeDesign.MINIMAL) 6f else 0f, spaceAfterPt = 3f),
            )
        }
        val parts = contactParts(contact)
        if (parts.isNotEmpty()) {
            val runs = parts.flatMapIndexed { i, run ->
                val styled = run.copy(colorArgb = if (run.link != null && !onFill) look.accent else text)
                if (i == 0) listOf(styled) else listOf(DocRun(DOT, colorArgb = muted), styled)
            }
            blocks += DocParagraph(runs, ParagraphStyle(spaceAfterPt = HEADER_AFTER))
        }
        return blocks
    }

    private fun nameSize(look: Look): Float = (look.body * NAME_SCALE).coerceAtMost(NAME_MAX)

    private fun contactParts(contact: ContactInfo): List<DocRun> = buildList {
        contact.phone.trim().takeIf { it.isNotEmpty() }?.let { add(DocRun(it)) }
        contact.email.trim().takeIf { it.isNotEmpty() }?.let { add(DocRun(it, link = "mailto:$it")) }
        contact.location.trim().takeIf { it.isNotEmpty() }?.let { add(DocRun(it)) }
        contact.links.map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(DocRun(it, link = webLink(it))) }
    }

    private fun webLink(text: String): String? {
        val lower = text.lowercase()
        return when {
            lower.startsWith("https://") -> text
            lower.startsWith("http://") -> "https://" + text.substring("http://".length)
            ' ' !in text && '.' in text -> "https://$text"
            else -> null
        }
    }

    // endregion

    // region sections

    private fun section(section: ResumeSection, look: Look, inSide: Boolean): List<DocBlock> {
        val text = if (inSide) look.sideText else TEXT
        val muted = if (inSide) look.sideMuted else MUTED
        val sub = if (inSide && look.side?.fill?.let(::isDark) == true) look.sideText else look.accent
        val blocks = mutableListOf<DocBlock>(heading(section.title, look, inSide))
        section.text.split(Regex("\\n\\s*\\n"))
            .map { it.trim().replace(Regex("\\s*\\n\\s*"), " ") }
            .filter { it.isNotEmpty() }
            .forEach { blocks += DocParagraph(listOf(DocRun(it, colorArgb = text)), ParagraphStyle(spaceAfterPt = 4f)) }
        val entries = section.entries.filter { it.hasContent() }
        when (section.kind) {
            SectionKind.SKILLS -> entries.forEach { blocks += skills(it, inSide, text, look.accent) }
            SectionKind.LANGUAGES -> entries.forEach {
                blocks += ResumeRenderer.languageLine(it, if (inSide) sub else look.accent, text)
            }
            SectionKind.ACHIEVEMENTS, SectionKind.INTERESTS -> entries.forEach {
                blocks += compact(it, text, muted, sub)
            }
            else -> entries.forEach { blocks += entry(it, text, muted, sub) }
        }
        return blocks
    }

    private fun heading(title: String, look: Look, inSide: Boolean): DocParagraph {
        val raw = title.trim().ifEmpty { " " }
        val minimal = look.design == ResumeDesign.MINIMAL
        val color = when {
            inSide -> look.sideHeading
            look.design == ResumeDesign.PROFESSIONAL || look.design == ResumeDesign.EXECUTIVE -> TEXT
            minimal -> MUTED
            else -> look.accent
        }
        val rule = when {
            minimal -> null
            inSide && look.side?.fill?.let(::isDark) == true -> ON_DARK_RULE
            look.design == ResumeDesign.PROFESSIONAL -> TEXT
            look.design == ResumeDesign.EXECUTIVE -> RULE_GREY
            else -> look.accent
        }
        return DocParagraph(
            listOf(DocRun(raw.uppercase(), bold = true, sizePt = look.body * HEADING_SCALE, colorArgb = color)),
            ParagraphStyle(
                heading = 2,
                spaceBeforePt = if (minimal) MINIMAL_BEFORE else HEADING_BEFORE,
                spaceAfterPt = HEADING_AFTER,
                lineSpacing = 1f,
                bottomBorderArgb = rule,
                keepWithNext = true,
            ),
        )
    }

    /** Title, then the organisation in the accent colour, then dates and place, then bullets. */
    private fun entry(entry: ResumeEntry, text: Int, muted: Int, accent: Int): List<DocBlock> {
        val blocks = mutableListOf<DocBlock>()
        val bullets = ResumeEdits.bulletsFromText(entry.bullets.joinToString("\n"))
        val meta = listOf(entry.dates, entry.location).map { it.trim() }.filter { it.isNotEmpty() }
        val subtitle = entry.subtitle.trim()
        val title = entry.title.trim()
        if (title.isNotEmpty()) {
            blocks += DocParagraph(
                listOf(DocRun(title, bold = true, colorArgb = text)),
                ParagraphStyle(spaceBeforePt = ENTRY_BEFORE, spaceAfterPt = 1f, keepWithNext = true),
            )
        }
        if (subtitle.isNotEmpty()) {
            blocks += DocParagraph(
                listOf(DocRun(subtitle, bold = title.isEmpty(), colorArgb = accent)),
                ParagraphStyle(
                    spaceBeforePt = if (title.isEmpty()) ENTRY_BEFORE else 0f,
                    spaceAfterPt = 1f,
                    keepWithNext = true,
                ),
            )
        }
        if (meta.isNotEmpty()) {
            blocks += DocParagraph(
                listOf(DocRun(meta.joinToString(DOT), italic = true, sizePt = null, colorArgb = muted)),
                ParagraphStyle(spaceAfterPt = 2f, keepWithNext = bullets.isNotEmpty()),
            )
        }
        bullets.forEachIndexed { i, line ->
            blocks += DocParagraph(
                listOf(DocRun(line, colorArgb = text)),
                ParagraphStyle(list = ListKind.BULLET, spaceAfterPt = if (i == bullets.lastIndex) ENTRY_AFTER else 1f),
            )
        }
        if (bullets.isEmpty() && blocks.isNotEmpty()) {
            val last = blocks.removeAt(blocks.lastIndex) as DocParagraph
            blocks += last.copy(style = last.style.copy(spaceAfterPt = ENTRY_AFTER, keepWithNext = false))
        }
        return blocks
    }

    private fun compact(entry: ResumeEntry, text: Int, muted: Int, accent: Int): List<DocBlock> {
        val blocks = mutableListOf<DocBlock>()
        val lines = (listOf(entry.subtitle) + ResumeEdits.bulletsFromText(entry.bullets.joinToString("\n")))
            .map { it.trim() }.filter { it.isNotEmpty() }
        if (entry.title.isNotBlank()) {
            blocks += DocParagraph(
                listOf(DocRun(entry.title.trim(), bold = true, colorArgb = if (text == WHITE) text else accent)),
                ParagraphStyle(spaceBeforePt = 2f, spaceAfterPt = 1f, keepWithNext = lines.isNotEmpty()),
            )
        }
        lines.forEach {
            blocks += DocParagraph(listOf(DocRun(it, colorArgb = muted)), ParagraphStyle(spaceAfterPt = 1f))
        }
        if (blocks.isNotEmpty()) {
            val last = blocks.removeAt(blocks.lastIndex) as DocParagraph
            blocks += last.copy(style = last.style.copy(spaceAfterPt = ENTRY_AFTER, keepWithNext = false))
        }
        return blocks
    }

    /** In the side column a group name over its skills joined with dots; in the main column "Group: a, b". */
    private fun skills(entry: ResumeEntry, inSide: Boolean, text: Int, accent: Int): List<DocBlock> {
        val skills = ResumeEdits.skillsFromText(entry.bullets.joinToString("\n"))
        val group = entry.title.trim()
        if (!inSide) {
            val runs = buildList {
                if (group.isNotEmpty()) {
                    add(
                        DocRun(group + if (skills.isEmpty()) "" else ": ", bold = true, colorArgb = text),
                    )
                }
                if (skills.isNotEmpty()) add(DocRun(skills.joinToString(", "), colorArgb = text))
            }
            return listOf(DocParagraph(runs, ParagraphStyle(spaceAfterPt = 3f)))
        }
        val blocks = mutableListOf<DocBlock>()
        if (group.isNotEmpty()) {
            blocks += DocParagraph(
                listOf(DocRun(group, bold = true, colorArgb = if (text == WHITE) text else accent)),
                ParagraphStyle(spaceBeforePt = 2f, spaceAfterPt = 1f, keepWithNext = skills.isNotEmpty()),
            )
        }
        if (skills.isNotEmpty()) {
            blocks += DocParagraph(
                listOf(DocRun(skills.joinToString(DOT), colorArgb = text)),
                ParagraphStyle(spaceAfterPt = ENTRY_AFTER, lineSpacing = SKILL_SPACING),
            )
        }
        return blocks
    }

    // endregion

    // region colour

    /** [color] mixed with black; [amount] 0 is the colour, 1 is black. */
    fun shade(color: Int, amount: Float): Int {
        fun mix(shift: Int): Int = (((color shr shift) and BYTE) * (1 - amount)).toInt().coerceIn(0, BYTE) shl shift
        return OPAQUE or mix(RED_SHIFT) or mix(GREEN_SHIFT) or mix(0)
    }

    /** Perceived brightness below the middle: white text reads better on it. */
    fun isDark(color: Int): Boolean {
        val r = (color shr RED_SHIFT) and BYTE
        val g = (color shr GREEN_SHIFT) and BYTE
        val b = color and BYTE
        return (R_WEIGHT * r + G_WEIGHT * g + B_WEIGHT * b) / BYTE < DARK_LIMIT
    }

    // endregion

    private val SIDE_KINDS = setOf(
        SectionKind.SKILLS,
        SectionKind.LANGUAGES,
        SectionKind.CERTIFICATIONS,
        SectionKind.COURSES,
        SectionKind.ACHIEVEMENTS,
        SectionKind.INTERESTS,
    )
    private val EDUCATION_IN_SIDE = setOf(ResumeDesign.EXECUTIVE, ResumeDesign.MODERN)

    private const val JPEG = "image/jpeg"
    private const val DOT = "  ·  "
    private const val MARGIN = 36f
    private const val NAME_SCALE = 2.3f
    private const val NAME_MAX = 30f
    private const val HEADLINE_SCALE = 1.15f
    private const val HEADING_SCALE = 1.1f
    private const val HEADING_BEFORE = 12f
    private const val MINIMAL_BEFORE = 16f
    private const val HEADING_AFTER = 5f
    private const val HEADER_AFTER = 6f
    private const val ENTRY_BEFORE = 4f
    private const val ENTRY_AFTER = 6f
    private const val SKILL_SPACING = 1.3f
    private const val BANNER_PAD_PLAIN = 30f
    private const val BANNER_PAD_FILLED = 24f
    private const val SIDE_PHOTO = 110f
    private const val BANNER_PHOTO = 92f
    private const val PHOTO_ASPECT = 531f / 413f
    private const val EXECUTIVE_WIDTH = 0.34f
    private const val MODERN_WIDTH = 0.33f
    private const val LIGHT_WIDTH = 0.33f
    private const val EXECUTIVE_SHADE = 0.45f
    private const val SOFT = 0.09f

    private const val TEXT = -0xdedede // 0xFF212122
    private const val MUTED = -0xa5a5a6 // 0xFF5A5A5A
    private const val WHITE = -0x1
    private const val ON_DARK_MUTED = -0x2a2521 // 0xFFD5DADF
    private const val ON_DARK_RULE = -0x6f6a66 // 0xFF90959A
    private const val RULE_GREY = -0x3a3a3b // 0xFFC5C5C5
    private const val OPAQUE = -0x1000000
    private const val BYTE = 0xFF
    private const val RED_SHIFT = 16
    private const val GREEN_SHIFT = 8
    private const val R_WEIGHT = 0.299f
    private const val G_WEIGHT = 0.587f
    private const val B_WEIGHT = 0.114f
    private const val DARK_LIMIT = 0.6f
}
