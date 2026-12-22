package com.mrfilefixit.core.domain.prefs

/**
 * When to ask for a Play Store rating. The timing is neutral: it depends only on how many results were saved or
 * shared, never on whether the user seems happy, and nothing is asked first.
 */
data class RatingState(
    val deliveries: Int = 0,
    val promptsAnswered: Int = 0,
    /** The user went to the rating page, from the prompt or from Settings. */
    val finished: Boolean = false,
) {
    /** Due after the third result, once more after the twentieth if the answer was "Not now", then never again. */
    val isPromptDue: Boolean
        get() = !finished && PROMPT_AFTER.getOrNull(promptsAnswered)?.let { deliveries >= it } == true

    private companion object {
        val PROMPT_AFTER = listOf(3, 20)
    }
}
