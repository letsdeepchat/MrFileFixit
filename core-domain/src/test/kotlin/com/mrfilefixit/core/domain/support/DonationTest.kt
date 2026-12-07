package com.mrfilefixit.core.domain.support

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class DonationTest {
    @Test
    fun `the ids are the requested plain values`() {
        assertEquals("Deepak Chaudhari", Donation.PAYEE_NAME)
        assertEquals("deepakchaudhari705@okicici", Donation.UPI_ID)
        assertEquals("@MrFileFixit", Donation.PAYPAL_ID)
    }

    @Test
    fun `nothing copyable is a link or a payment uri`() {
        Donation.copyableIds.forEach { id ->
            assertFalse("://" in id, id)
            assertFalse(id.startsWith("upi:", ignoreCase = true), id)
            assertFalse("paypal.me" in id.lowercase(), id)
            assertFalse(id.contains('/'), id)
        }
    }
}
