package com.mrfilefixit.core.domain.resume

import com.mrfilefixit.core.domain.document.FontFamily
import com.mrfilefixit.core.domain.document.PageSetup
import kotlinx.serialization.Serializable

/**
 * A resume draft as the user edits it. It is stored as JSON in app-private storage (see [ResumeJson]) and
 * embedded in exported DOCX files, so a draft can be re-opened from either.
 *
 * The profile photo is not part of the JSON; [hasPhoto] says whether the repository holds one for [id].
 */
@Serializable
data class Resume(
    val id: String,
    val templateId: String,
    val contact: ContactInfo = ContactInfo(),
    val sections: List<ResumeSection> = emptyList(),
    val style: ResumeStyle = ResumeStyle(),
    val hasPhoto: Boolean = false,
    val updatedAtMillis: Long = 0,
) {
    /** Name shown in the saved-resumes list and used for exported file names. */
    val displayName: String get() = contact.fullName.ifBlank { DEFAULT_NAME }

    override fun toString(): String = "Resume(template=$templateId, sections=${sections.size})"

    companion object {
        const val DEFAULT_NAME = "Resume"
    }
}

@Serializable
data class ContactInfo(
    val fullName: String = "",
    /** One line under the name, e.g. "Senior Android Engineer". */
    val headline: String = "",
    val email: String = "",
    val phone: String = "",
    val location: String = "",
    /** Portfolio, LinkedIn, GitHub or any other links, one per entry. */
    val links: List<String> = emptyList(),
)

/** The blocks a resume can contain. CUSTOM sections can be added any number of times. */
@Serializable
enum class SectionKind {
    SUMMARY,
    EXPERIENCE,
    EDUCATION,
    SKILLS,
    PROJECTS,
    CERTIFICATIONS,
    CUSTOM,

    /** Key achievements: a short title and one or two lines on what was achieved. */
    ACHIEVEMENTS,

    /** Languages: the language, a level in words and an optional 1–5 rating shown as dots. */
    LANGUAGES,

    /** Training and courses, laid out like certifications. */
    COURSES,

    /** Volunteering, laid out like experience. */
    VOLUNTEERING,

    /** Interests and hobbies: a title and an optional short line. */
    INTERESTS,
    ;

    /** Summary is free text; every other kind is a list of entries. */
    val isText: Boolean get() = this == SUMMARY

    /** Short entries (no place, dates or bullets): the subtitle is the only other line. */
    val isCompact: Boolean get() = this == ACHIEVEMENTS || this == LANGUAGES || this == INTERESTS
}

/** Which column a section goes in when the design has two. AUTO follows the design's own choice. */
@Serializable
enum class SectionColumn { AUTO, MAIN, SIDE }

@Serializable
data class ResumeSection(
    val id: String,
    val kind: SectionKind,
    val title: String,
    val visible: Boolean = true,
    /** Body of a SUMMARY section, or an optional intro paragraph for the others. */
    val text: String = "",
    val entries: List<ResumeEntry> = emptyList(),
    /** Used by two-column designs only. */
    val column: SectionColumn = SectionColumn.AUTO,
)

/**
 * One job, degree, project, certificate or skill group. Which fields matter depends on the section:
 * a skill group uses [title] as the group name and [bullets] as its skills.
 */
@Serializable
data class ResumeEntry(
    val id: String,
    /** Job title, degree, project name, certificate or skill group. */
    val title: String = "",
    /** Employer, institution, issuer or tech stack. */
    val subtitle: String = "",
    val location: String = "",
    /** Free text such as "Jun 2021 – Present", so any date style works. */
    val dates: String = "",
    val bullets: List<String> = emptyList(),
    /** 0 for none, else 1–5; languages show it as dots. */
    val rating: Int = 0,
) {
    companion object {
        const val MAX_RATING = 5
    }
}

@Serializable
enum class ResumeFont(val family: FontFamily) {
    SANS(FontFamily.SANS),
    SERIF(FontFamily.SERIF),
    CONDENSED(FontFamily.CONDENSED),
    MONO(FontFamily.MONO),
}

@Serializable
enum class ResumePaper(val widthPt: Float, val heightPt: Float) {
    A4(PageSetup.A4_WIDTH, PageSetup.A4_HEIGHT),
    LETTER(PageSetup.LETTER_WIDTH, PageSetup.LETTER_HEIGHT),
}

@Serializable
data class ResumeStyle(
    val font: ResumeFont = ResumeFont.SANS,
    /** Body text size in points; headings scale from it. */
    val bodySizePt: Float = DEFAULT_BODY_SIZE,
    /** Packed ARGB colour of the name, section headings and rules. */
    val accentArgb: Int = DEFAULT_ACCENT,
    val paper: ResumePaper = ResumePaper.A4,
    /** The page design. Drafts made before designs existed keep the single-column CLASSIC look. */
    val design: ResumeDesign = ResumeDesign.CLASSIC,
    /** Designed layouts (not CLASSIC) show the photo as a circle when true, as a rounded rectangle when false. */
    val roundPhoto: Boolean = true,
) {
    companion object {
        const val MIN_BODY_SIZE = 9f
        const val MAX_BODY_SIZE = 13f
        const val DEFAULT_BODY_SIZE = 10.5f
        const val DEFAULT_ACCENT = -0xdcaa6b // 0xFF235595
    }
}

/** A saved draft in the list, without loading its sections. */
data class ResumeSummary(
    val id: String,
    val name: String,
    val templateId: String,
    val updatedAtMillis: Long,
) {
    override fun toString(): String = "ResumeSummary(template=$templateId)"
}
