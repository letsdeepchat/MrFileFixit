package com.mrfilefixit.core.domain.support

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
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
    fun `the real launch screen has no sponsor yet`() {
        assertNull(Sponsorship.launchSponsor)
    }

    @Test
    fun `the demo sponsor is Lokira Labs and never a real sponsor`() {
        assertEquals("Lokira Labs", Sponsorship.DEMO_SPONSOR_NAME)
        assertTrue(Sponsorship.currentSponsors.none { it.name == Sponsorship.DEMO_SPONSOR_NAME })
        assertNotEquals(Sponsorship.DEMO_SPONSOR_NAME, Sponsorship.launchSponsor?.name)
    }

    @Test
    fun `the demo brand comes from one config with its bundled logo`() {
        assertEquals(Sponsorship.DEMO_SPONSOR_NAME, Sponsorship.demoSponsor.name)
        assertEquals("lokira_labs", Sponsorship.demoSponsor.logoKey)
        assertTrue(Sponsorship.demoSponsor.active)
        assertNull(Sponsorship.activeLaunchSponsor)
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
