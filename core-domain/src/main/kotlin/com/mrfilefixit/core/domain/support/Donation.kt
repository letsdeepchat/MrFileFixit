package com.mrfilefixit.core.domain.support

/**
 * Optional, voluntary support for the developer, shown as plain text the user can copy. The app has no payment
 * code: no links, no QR codes, no `upi://` or browser intents and no Play Billing. The user pastes an ID into their
 * own UPI or PayPal app. Nothing is recorded and nothing is unlocked.
 */
object Donation {
    const val PAYEE_NAME = "Deepak Chaudhari"

    /** Personal UPI ID, copied to the clipboard on request. */
    const val UPI_ID = "deepakchaudhari705@okicici"

    /** PayPal username, copied to the clipboard on request. Deliberately not a URL. */
    const val PAYPAL_ID = "@MrFileFixit"

    /** Everything the support screen can copy. None of it is a link or a payment URI. */
    val copyableIds: List<String> = listOf(UPI_ID, PAYPAL_ID)
}
