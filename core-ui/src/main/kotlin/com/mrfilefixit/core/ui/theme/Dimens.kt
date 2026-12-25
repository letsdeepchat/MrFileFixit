package com.mrfilefixit.core.ui.theme

import androidx.compose.ui.unit.dp

/** Spacing and sizing tokens on an 8 dp grid (4 dp only for tight icon/text gaps). */
object Dimens {
    /** Material and accessibility minimum for anything tappable. */
    val MinTouchTarget = 48.dp
    val SpaceXs = 4.dp
    val SpaceS = 8.dp
    val SpaceM = 16.dp
    val SpaceL = 24.dp
    val SpaceXl = 32.dp

    /** Horizontal padding for compact rows and lists. */
    val ScreenPadding = 16.dp

    /** Padding inside section cards. */
    val SectionPadding = 20.dp

    /** Primary action buttons: 52 dp tall with a 12 dp corner radius. */
    val PrimaryButtonHeight = 52.dp
    val ButtonCorner = 12.dp
    val CardCorner = 16.dp
    val IconBadge = 56.dp

    /** Icon badge in list rows (More, Recent history). */
    val IconBadgeSmall = 40.dp
    val ThumbnailSize = 96.dp
    val CardMaxWidth = 720.dp
}
