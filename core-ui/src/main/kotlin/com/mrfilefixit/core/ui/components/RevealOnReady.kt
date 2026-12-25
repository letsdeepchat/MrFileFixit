package com.mrfilefixit.core.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import kotlinx.coroutines.delay

/**
 * Scrolls this preview into view once, when a new result is ready: put it on the preview container of a tool screen
 * and pass a [key] that is unique per result (the output's path). The scroll is smooth and stops inside the scroll
 * area, which already sits between the top app bar and the sticky Save / Share bar, so neither covers the preview; a
 * preview taller than the screen is aligned by its top. With animations turned off in system settings Compose
 * finishes the scroll at once (instant jump).
 *
 * It never fights the user: the same result is revealed only once (remembered across rotation and tab switches), so
 * scrolling back up to change settings stays put until a brand-new result arrives.
 */
fun Modifier.revealWhenReady(key: String?): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var revealed by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(key) {
        if (key == null || key == revealed) return@LaunchedEffect
        // Let the preview lay out at its real height first (images decode a moment after the card appears).
        delay(LAYOUT_SETTLE_MS)
        revealed = key
        requester.bringIntoView()
    }
    bringIntoViewRequester(requester)
}

/**
 * [revealWhenReady] for screens built on a LazyColumn whose result is the last item: a lazy list does not compose an
 * item that is still below the screen, so this scrolls the list itself. Same rules: smooth, once per [key], never
 * again for the same result.
 */
@Composable
fun RevealLastItemWhenReady(listState: LazyListState, key: String?) {
    var revealed by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(key) {
        if (key == null || key == revealed) return@LaunchedEffect
        delay(LAYOUT_SETTLE_MS)
        revealed = key
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }
}

private const val LAYOUT_SETTLE_MS = 120L
