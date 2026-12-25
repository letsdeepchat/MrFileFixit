package com.mrfilefixit.core.domain.support

/*
 * Voluntary sponsorship. Edit the tiers and amounts here; the Become a Sponsor screen, the Help answers and the email
 * template all read from this file, so nothing else changes.
 *
 * Google Play policy note for the developer: this works without Play Billing because nothing in the app is sold or
 * unlocked. Sponsors pay outside the app after an email conversation, and every user gets exactly the same app. Before
 * ever adding an in-app payment button, a checkout page or an external payment link, check the current Google Play
 * Payments policy, the User Choice Billing / external offers programmes and the India-specific billing rules, and the
 * ads policy and the "Contains ads" declaration (a paid sponsor logo may count as promotional content there).
 */

/** What a sponsor gets in return: a credit inside the app, nothing else. */
enum class SponsorRecognition {
    /** The sponsor's name or brand as text in the Sponsors section of Support the developer. */
    NAME_CREDIT,

    /** "Sponsored by" with the sponsor's name and logo, shown first in the Sponsors section. */
    FEATURED_WITH_LOGO,
}

data class SponsorTier(
    val id: String,
    val amountInr: Int,
    val durationMonths: Int,
    val recognition: SponsorRecognition,
)

/** A real sponsor, added by the developer after payment. [logoKey] names a bundled logo, if the tier includes one. */
data class Sponsor(val name: String, val tierId: String, val logoKey: String? = null)

object Sponsorship {
    /** Where sponsors write. Also used in Help & FAQ. */
    const val CONTACT_EMAIL = "deepakchaudhari705@gmail.com"

    const val EMAIL_SUBJECT = "Sponsorship Inquiry - Mr File Fixit"

    val tiers: List<SponsorTier> = listOf(
        SponsorTier(
            id = "community",
            amountInr = 5_000,
            durationMonths = 3,
            recognition = SponsorRecognition.NAME_CREDIT,
        ),
        SponsorTier(
            id = "featured",
            amountInr = 10_000,
            durationMonths = 12,
            recognition = SponsorRecognition.FEATURED_WITH_LOGO,
        ),
    )

    /**
     * Current sponsors, newest first. Empty until someone really sponsors: the screen then shows "Be the first
     * sponsor". Never add placeholder or sample names here.
     */
    val currentSponsors: List<Sponsor> = emptyList()

    /** "₹5,000": rupee sign and Indian-style grouping (also right for lakhs: ₹1,00,000). */
    fun formatInr(amount: Int): String {
        val digits = amount.toString()
        if (digits.length <= THOUSANDS) return "₹$digits"
        val head = digits.dropLast(THOUSANDS)
        val grouped = head.reversed().chunked(2).joinToString(",").reversed()
        return "₹$grouped,${digits.takeLast(THOUSANDS)}"
    }

    private const val THOUSANDS = 3
}

/**
 * The email a prospective sponsor sends, pre-filled. In English, because the developer reads it; the sender keeps one
 * tier line and adds their name.
 */
fun Sponsorship.emailBody(): String = buildString {
    appendLine("Hello,")
    appendLine()
    appendLine("I would like to sponsor Mr File Fixit.")
    appendLine()
    appendLine("Preferred tier (keep one):")
    tiers.forEach { tier ->
        val period = when (tier.durationMonths) {
            MONTHS_PER_YEAR -> "annual"
            else -> "quarterly, ${tier.durationMonths} months"
        }
        val credit = when (tier.recognition) {
            SponsorRecognition.NAME_CREDIT -> "name credit"
            SponsorRecognition.FEATURED_WITH_LOGO -> "featured credit with logo"
        }
        appendLine("- ${formatInr(tier.amountInr)} ($period, $credit)")
    }
    appendLine()
    appendLine("Name or brand to credit:")
    appendLine("Website (optional):")
    appendLine()
    appendLine("I understand that sponsorship is voluntary and gives no features, control or user data.")
    appendLine()
    append("Thank you")
}

private const val MONTHS_PER_YEAR = 12
