package com.mrfilefixit.feature.files.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.share.shareFile
import kotlinx.coroutines.Dispatchers

/**
 * Hosts the viewer for [uri] (opened from another app). [onOpenTool] hands the same file to Image tools or PDF tools;
 * Share passes the original file on with a read-only grant for that one file.
 */
@Composable
fun ViewerRouteContent(
    uri: String,
    mimeType: String?,
    onBack: () -> Unit,
    onOpenTool: (ViewerTool, String) -> Unit,
) {
    val viewModel = hiltViewModel<ViewerViewModel, ViewerViewModel.Factory>(key = uri) { it.create(uri, mimeType) }
    val state by viewModel.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val context = LocalContext.current
    val chooser = stringResource(CoreR.string.share_chooser_title)
    val actions = remember(viewModel) {
        ViewerActions(
            onBack = onBack,
            onShare = {
                val file = viewModel.state.value.file
                if (file != null) context.shareFile(file.uri, file.mimeType ?: mimeType ?: ANY, chooser)
            },
            onOpenTool = { tool -> onOpenTool(tool, uri) },
            onRetry = viewModel::load,
            onCancel = viewModel::onCancel,
        )
    }
    ViewerScreen(state, actions)
}

private const val ANY = "*/*"
