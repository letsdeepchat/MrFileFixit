package com.mrfilefixit.core.domain.support

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SponsorshipTest {
    @Test
    fun `the two tiers are the requested amounts, durations and credits`() {
        val (community, featured) = Sponsorship.tiers
        assertEquals(5_000, community.amountInr)
        assertEquals(3, community.durationMonths)
        assertEquals(SponsorRecognition.NAME_CREDIT, community.recognition)
        assertEquals(10_000, featured.amountInr)
        assertEquals(12, featured.durationMonths)
        assertEquals(SponsorRecognition.FEATURED_WITH_LOGO, featured.recognition)
    }

    @Test
    fun `no sponsor is made up`() {
        assertTrue(Sponsorship.currentSponsors.isEmpty())
    }

    @Test
    fun `the contact is a plain email address, not a link`() {
        assertEquals("deepakchaudhari705@gmail.com", Sponsorship.CONTACT_EMAIL)
        assertTrue("://" !in Sponsorship.CONTACT_EMAIL)
    }

    @Test
    fun `amounts use the rupee sign and Indian grouping`() {
        assertEquals("₹5,000", Sponsorship.formatInr(5_000))
        assertEquals("₹10,000", Sponsorship.formatInr(10_000))
        assertEquals("₹1,00,000", Sponsorship.formatInr(100_000))
        assertEquals("₹500", Sponsorship.formatInr(500))
    }

    @Test
    fun `the email lets the sender pick either tier`() {
        val body = Sponsorship.emailBody()
        assertTrue("₹5,000" in body, body)
        assertTrue("₹10,000" in body, body)
    }
}
