package com.mrfilefixit.feature.image.ui

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.error.ErrorSnackbarEffect
import com.mrfilefixit.core.ui.share.shareFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable

/**
 * Image tools. [examId] and [document] (a DocumentKind name) open Resize with that exam upload's preset
 * applied: exact pixels, crop to fill and the exam's KB window. [uris] opens the tools with those images already
 * loaded (a file reopened from Recent Changes).
 */
@Serializable
data class ImageRoute(
    val examId: String? = null,
    val document: String? = null,
    val uris: List<String> = emptyList(),
)

/** Image tools opened on their own screen (from an exam or Recent Changes); [onExit] closes it. */
fun NavGraphBuilder.imageScreen(onOpenOcr: () -> Unit = {}, onExit: () -> Unit = {}) {
    composable<ImageRoute> { entry ->
        ImageTab(onOpenOcr, onExit = onExit, initialUris = entry.toRoute<ImageRoute>().uris)
    }
}

/**
 * The Images tab. With files loaded the workspace is an inner screen: its back button (and the system back)
 * clears it, asking first when a result has not been saved. [onExit] is set when the tools have a screen of
 * their own, and is then also the back button of the empty workspace.
 */
@Composable
fun ImageTab(
    onOpenOcr: () -> Unit,
    modifier: Modifier = Modifier,
    onExit: (() -> Unit)? = null,
    initialUris: List<String> = emptyList(),
    viewModel: ImageToolViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    // Files handed over on opening (Recent Changes) are loaded once, not again after rotation.
    var loadedInitial by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialUris) {
        if (!loadedInitial && initialUris.isNotEmpty()) {
            loadedInitial = true
            viewModel.onFilesPicked(initialUris)
        }
    }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val chooser = stringResource(CoreR.string.share_chooser_title)
    var snackError by remember { mutableStateOf<AppError?>(null) }
    ErrorSnackbarEffect(snackError, snackbar) { snackError = null }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ImageEffect.Share -> context.shareFiles(effect.uris, effect.mimeType, chooser)
                is ImageEffect.ShowError -> snackError = effect.error
            }
        }
    }
    val actions = remember(viewModel) {
        ImageToolActions(
            onTool = viewModel::onToolSelected,
            onPick = viewModel::onFilesPicked,
            onOptions = viewModel::onOptionsChanged,
            onResize = viewModel::onResizeEdit,
            onRun = viewModel::onRun,
            onCancel = viewModel::onCancel,
            onSave = { index, uri ->
                viewModel.state.value.outputs.getOrNull(index)?.let { viewModel.onSave(it, uri) }
            },
            onShareAll = viewModel::onShareAll,
            onReset = viewModel::onReset,
            canEncode = viewModel::canEncode,
        )
    }
    ImageToolScreen(
        state,
        actions,
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        onOpenOcr = onOpenOcr,
        onExit = onExit,
    )
}
