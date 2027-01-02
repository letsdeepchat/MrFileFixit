package com.mrfilefixit.core.ui.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.MutableThreePaneScaffoldState
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * Keeps a list-detail screen in step with the window. The library works out the new number of panes when the phone is
 * rotated, but shows it only at the next navigation, so a phone turned back upright kept two narrow panes.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun FollowWindowSize(navigator: ThreePaneScaffoldNavigator<*>) {
    LaunchedEffect(navigator, navigator.scaffoldDirective.maxHorizontalPartitions) {
        val state = navigator.scaffoldState as? MutableThreePaneScaffoldState ?: return@LaunchedEffect
        if (state.targetState != navigator.scaffoldValue) state.snapTo(navigator.scaffoldValue)
    }
}
