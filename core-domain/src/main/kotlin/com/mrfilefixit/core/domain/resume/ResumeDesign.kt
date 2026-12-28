package com.mrfilefixit.core.domain.resume

import kotlinx.serialization.Serializable

/**
 * The page design of a resume, chosen independently of the field template (which supplies sample content).
 * Every design takes the same draft, so switching keeps all text; empty fields simply leave no trace.
 */
@Serializable
enum class ResumeDesign(
    /** Whether the design has a side column, so the editor offers the "side column" switch per section. */
    val twoColumn: Boolean,
) {
    /** One column of plain text, the most ATS-friendly. The original design. */
    CLASSIC(twoColumn = false),

    /** A dark accent column on the right with the photo, key achievements, skills and languages. */
    EXECUTIVE(twoColumn = true),

    /** A coloured column on the left with the photo, education and skills; experience on the right. */
    MODERN(twoColumn = true),

    /** Name and round photo across the top, then a wide main column and a narrow side column on white. */
    PROFESSIONAL(twoColumn = true),

    /** A softly tinted side column and a ringed round photo in the header: for creative and people roles. */
    CREATIVE(twoColumn = true),

    /** A bold colour band across the top with the photo and name, then one clean column. */
    SPOTLIGHT(twoColumn = false),

    /** Generous white space, a thin rule under the name and small-caps headings in one column. */
    MINIMAL(twoColumn = false),
}
