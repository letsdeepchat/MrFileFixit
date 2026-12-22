package com.mrfilefixit.core.domain.prefs

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RatingStateTest {
    @Test
    fun `nobody is asked before the app has been useful a few times`() {
        assertFalse(RatingState(deliveries = 2).isPromptDue)
        assertTrue(RatingState(deliveries = 3).isPromptDue)
    }

    @Test
    fun `after not now it asks once more, much later, then never again`() {
        assertFalse(RatingState(deliveries = 19, promptsAnswered = 1).isPromptDue)
        assertTrue(RatingState(deliveries = 20, promptsAnswered = 1).isPromptDue)
        assertFalse(RatingState(deliveries = 500, promptsAnswered = 2).isPromptDue)
    }

    @Test
    fun `someone who opened the rating page is not asked again`() {
        assertFalse(RatingState(deliveries = 50, promptsAnswered = 1, finished = true).isPromptDue)
    }
}
