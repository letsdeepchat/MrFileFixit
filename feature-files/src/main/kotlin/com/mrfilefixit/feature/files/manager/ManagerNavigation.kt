package com.mrfilefixit.feature.files.manager

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/** The File Manager and the video and music library, opened from Home. */
fun NavGraphBuilder.fileManagerScreens(onBack: () -> Unit, onOpenFileManager: () -> Unit) {
    composable<FileManagerRoute> { FileManagerScreen(onBack) }
    composable<MediaLibraryRoute> { MediaLibraryScreen(onBack, onOpenFileManager) }
}
