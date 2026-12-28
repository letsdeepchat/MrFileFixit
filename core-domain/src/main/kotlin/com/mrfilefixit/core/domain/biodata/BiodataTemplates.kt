package com.mrfilefixit.core.domain.biodata

import com.mrfilefixit.core.domain.document.BorderStyle
import com.mrfilefixit.core.domain.document.FontFamily
import com.mrfilefixit.core.domain.document.ImageShape

/** How the main photo and the gallery are placed. */
enum class PhotoLayout {
    /** Main photo beside the personal details; other photos in a two-column grid at the end. */
    BESIDE_DETAILS,

    /** Profile photo beside the name; work samples large, the first across the full width. */
    SHOWCASE,

    /** Profile photo beside the name; work samples in an even two-column grid. */
    GRID,

    /** Main photo centred under the name, then every section at full width. */
    PORTRAIT_TOP,
}

/** How a label and its value are printed. */
enum class RowStyle {
    /** Label and value in two columns with every other row lightly shaded. */
    STRIPED,

    /** "Label  :  value" in three columns, as printed biodata cards do. */
    COLON,
}

/** How section headings look. */
enum class BiodataHeading {
    /** Centred, between thin rules, in the accent colour. */
    ORNAMENTAL,

    /** On a tinted band. */
    BAND,

    /** Accent text with a rule underneath. */
    RULE,

    /** Centred on a filled pill in the accent colour. */
    PILL,

    /** On a filled tab at the start of the line, in the accent colour. */
    TAB,
}

/** One of the bundled biodata designs. */
data class BiodataTemplate(
    val id: String,
    val kind: BiodataKind,
    val accentArgb: Int,
    val secondaryArgb: Int,
    val font: FontFamily,
    val border: BorderStyle?,
    val heading: BiodataHeading,
    val photoLayout: PhotoLayout,
    /** Page colour; null is white paper. */
    val backgroundArgb: Int? = null,
    /** Body text and value colour. */
    val textArgb: Int = DEFAULT_TEXT,
    /** Label colour. */
    val labelArgb: Int = DEFAULT_LABEL,
    /** Text on PILL and TAB headings. */
    val headingTextArgb: Int = WHITE,
    val rows: RowStyle = RowStyle.STRIPED,
    /** Shape of the main photo; the gallery stays rectangular. */
    val photoShape: ImageShape = ImageShape.RECT,
    /** A ring around a shaped main photo. */
    val photoRingArgb: Int? = null,
    /** Shown with a "Premium" mark in the gallery. Every design is free. */
    val premium: Boolean = false,
) {
    val isDark: Boolean get() = backgroundArgb?.let { luminance(it) < DARK_LIMIT } == true

    companion object {
        const val DEFAULT_TEXT = -0xe5e3dd // 0xFF1A1C23
        const val DEFAULT_LABEL = -0xc8c4b8 // 0xFF373B48
        const val WHITE = -0x1
        private const val DARK_LIMIT = 0.5f

        @Suppress("MagicNumber") // Rec. 601 luma weights.
        fun luminance(argb: Int): Float {
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }
    }
}

/**
 * The five biodata templates: three for marriage (traditional, classic, modern) and two portfolios
 * (photographer, creative). Colours are muted so they print well in colour and in black and white.
 */
object BiodataTemplates {
    val TRADITIONAL = BiodataTemplate(
        id = "marriage-traditional",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFF7A1E1E.toInt(),
        secondaryArgb = 0xFFB8892B.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.ORNATE,
        heading = BiodataHeading.ORNAMENTAL,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
    )
    val CLASSIC = BiodataTemplate(
        id = "marriage-classic",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFF1F3A5F.toInt(),
        secondaryArgb = 0xFFB8892B.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.DOUBLE,
        heading = BiodataHeading.BAND,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
    )
    val MODERN = BiodataTemplate(
        id = "marriage-modern",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFF0F766E.toInt(),
        secondaryArgb = 0xFF64748B.toInt(),
        font = FontFamily.SANS,
        border = BorderStyle.SINGLE,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
    )
    val PHOTOGRAPHER = BiodataTemplate(
        id = "portfolio-photographer",
        kind = BiodataKind.PORTFOLIO,
        accentArgb = 0xFF1F2937.toInt(),
        secondaryArgb = 0xFFD97706.toInt(),
        font = FontFamily.SANS,
        border = null,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.SHOWCASE,
    )
    val CREATIVE = BiodataTemplate(
        id = "portfolio-creative",
        kind = BiodataKind.PORTFOLIO,
        accentArgb = 0xFF9F3A22.toInt(),
        secondaryArgb = 0xFF3730A3.toInt(),
        font = FontFamily.SANS,
        border = BorderStyle.CORNERS,
        heading = BiodataHeading.BAND,
        photoLayout = PhotoLayout.GRID,
    )

    /** Deep maroon page, gold filigree corners, round photo with a gold ring. */
    val ROYAL_MAROON = BiodataTemplate(
        id = "marriage-royal-maroon",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFFE2B254.toInt(),
        secondaryArgb = 0xFFC99A3A.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.FILIGREE,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
        backgroundArgb = 0xFF4A0E17.toInt(),
        textArgb = 0xFFF8EBD3.toInt(),
        labelArgb = 0xFFE9C77B.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.CIRCLE,
        photoRingArgb = 0xFFE2B254.toInt(),
        premium = true,
    )

    /** Emerald green page with a gold royal frame, for an elegant, understated look. */
    val EMERALD = BiodataTemplate(
        id = "marriage-emerald",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFFD9B25F.toInt(),
        secondaryArgb = 0xFFB8923F.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.ROYAL,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
        backgroundArgb = 0xFF0B4A3A.toInt(),
        textArgb = 0xFFF3EEDD.toInt(),
        labelArgb = 0xFFE6CF8F.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.ROUNDED,
        photoRingArgb = 0xFFD9B25F.toInt(),
        premium = true,
    )

    /** Royal purple page, gold pill headings and the round photo centred at the top. */
    val ROYAL_PURPLE = BiodataTemplate(
        id = "marriage-royal-purple",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFFE7BD57.toInt(),
        secondaryArgb = 0xFFE7BD57.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.ROYAL,
        heading = BiodataHeading.PILL,
        photoLayout = PhotoLayout.PORTRAIT_TOP,
        backgroundArgb = 0xFF4B1036.toInt(),
        textArgb = 0xFFFBEFD9.toInt(),
        labelArgb = 0xFFF2CE7A.toInt(),
        headingTextArgb = 0xFF3A0C2A.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.CIRCLE,
        photoRingArgb = 0xFFE7BD57.toInt(),
        premium = true,
    )

    /** Cream page, ornate red and gold frame and red tab headings, the classic printed-card look. */
    val SAFFRON = BiodataTemplate(
        id = "marriage-saffron",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFF9E1B1B.toInt(),
        secondaryArgb = 0xFFC8962E.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.ORNATE,
        heading = BiodataHeading.TAB,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
        backgroundArgb = 0xFFFBF0D9.toInt(),
        textArgb = 0xFF2B1A12.toInt(),
        labelArgb = 0xFF6B2A12.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.ROUNDED,
        photoRingArgb = 0xFF9E1B1B.toInt(),
        premium = true,
    )

    /** Ivory page with gold filigree and soft gold heading bands. */
    val GOLDEN = BiodataTemplate(
        id = "marriage-golden",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFF8A5A12.toInt(),
        secondaryArgb = 0xFFC9A227.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.FILIGREE,
        heading = BiodataHeading.BAND,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
        backgroundArgb = 0xFFFFF8EA.toInt(),
        textArgb = 0xFF2E2414.toInt(),
        labelArgb = 0xFF6E4A10.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.ROUNDED,
        photoRingArgb = 0xFFC9A227.toInt(),
        premium = true,
    )

    /** Blush page with rose and leaf sprays in two corners, round photo with a rose ring. */
    val ROSE = BiodataTemplate(
        id = "marriage-rose",
        kind = BiodataKind.MARRIAGE,
        accentArgb = 0xFFB0305A.toInt(),
        secondaryArgb = 0xFF5E8C4A.toInt(),
        font = FontFamily.SERIF,
        border = BorderStyle.FLORAL,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.BESIDE_DETAILS,
        backgroundArgb = 0xFFFDF0EA.toInt(),
        textArgb = 0xFF3A2A2E.toInt(),
        labelArgb = 0xFF8A2A4A.toInt(),
        rows = RowStyle.COLON,
        photoShape = ImageShape.CIRCLE,
        photoRingArgb = 0xFFB0305A.toInt(),
        premium = true,
    )

    /** A dark studio page with amber accents for photographers and designers. */
    val STUDIO = BiodataTemplate(
        id = "portfolio-studio",
        kind = BiodataKind.PORTFOLIO,
        accentArgb = 0xFFF2B544.toInt(),
        secondaryArgb = 0xFF9AA4B2.toInt(),
        font = FontFamily.SANS,
        border = BorderStyle.CORNERS,
        heading = BiodataHeading.RULE,
        photoLayout = PhotoLayout.GRID,
        backgroundArgb = 0xFF16181D.toInt(),
        textArgb = 0xFFE9EAEC.toInt(),
        labelArgb = 0xFFF2B544.toInt(),
        photoShape = ImageShape.CIRCLE,
        photoRingArgb = 0xFFF2B544.toInt(),
        premium = true,
    )

    val all: List<BiodataTemplate> = listOf(
        ROYAL_MAROON,
        ROYAL_PURPLE,
        SAFFRON,
        EMERALD,
        GOLDEN,
        ROSE,
        TRADITIONAL,
        CLASSIC,
        MODERN,
        STUDIO,
        PHOTOGRAPHER,
        CREATIVE,
    )

    fun byId(id: String): BiodataTemplate = all.firstOrNull { it.id == id } ?: TRADITIONAL
}
