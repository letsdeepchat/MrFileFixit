package com.mrfilefixit.feature.files.manager

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute

/** The File Manager and the video and music library, opened from Home. */
fun NavGraphBuilder.fileManagerScreens(onBack: () -> Unit, onOpenFileManager: () -> Unit) {
    composable<FileManagerRoute> { entry -> FileManagerScreen(entry.toRoute<FileManagerRoute>(), onBack) }
    composable<MediaLibraryRoute> { entry ->
        MediaLibraryScreen(entry.toRoute<MediaLibraryRoute>(), onBack, onOpenFileManager)
    }
}
