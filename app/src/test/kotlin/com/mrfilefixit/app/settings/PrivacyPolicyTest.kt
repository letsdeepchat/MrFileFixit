package com.mrfilefixit.app.settings

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PrivacyPolicyTest {

    @Test
    fun `parses headings, notes and paragraphs and skips the title`() {
        val markdown = "# Title\n\n_Last updated: today_\n\nFirst line\nsame paragraph.\n\n## Contact\n\nEmail us.\n"
        val blocks = parsePolicy(markdown)
        assertEquals(
            listOf(
                PolicyBlock(PolicyBlock.Kind.NOTE, "Last updated: today"),
                PolicyBlock(PolicyBlock.Kind.PARAGRAPH, "First line same paragraph."),
                PolicyBlock(PolicyBlock.Kind.HEADING, "Contact"),
                PolicyBlock(PolicyBlock.Kind.PARAGRAPH, "Email us."),
            ),
            blocks,
        )
    }

    @Test
    fun `English and Hindi policies have the same sections and a real contact`() {
        val en = parsePolicy(asset("en.md"))
        val hi = parsePolicy(asset("hi.md"))
        val headings = { list: List<PolicyBlock> -> list.count { it.kind == PolicyBlock.Kind.HEADING } }
        assertEquals(headings(en), headings(hi))
        listOf(en, hi).forEach { policy ->
            val text = policy.joinToString(" ") { it.text }
            assertTrue("@" in text, "the policy names a contact email")
            assertFalse("PRIVACY_CONTACT_EMAIL" in text, "no placeholder is left")
        }
    }

    private fun asset(name: String): String = File("src/main/assets/privacy/$name").readText()
}
