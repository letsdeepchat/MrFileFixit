package com.mrfilefixit.feature.files.zip

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mrfilefixit.core.domain.job.JobState
import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.ui.R as CoreR
import com.mrfilefixit.core.ui.error.ErrorSnackbarEffect
import com.mrfilefixit.core.ui.save.rememberSaveLauncher
import com.mrfilefixit.core.ui.share.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable

/** ZIP tools, opened from More. [archive] opens a ZIP straight on the Extract side (from "Open with"). */
@Serializable
data class ZipRoute(val archive: String? = null)

fun NavGraphBuilder.zipScreen(onBack: () -> Unit) {
    composable<ZipRoute> { entry -> ZipRouteContent(entry.toRoute<ZipRoute>().archive, onBack) }
}

/** The ZIP tools screen for hosts outside the navigation graph (the file viewer). */
@Composable
fun ZipRouteContent(archive: String?, onBack: () -> Unit) {
    val viewModel = hiltViewModel<ZipViewModel, ZipViewModel.Factory> { it.create(archive) }
    val state by viewModel.state.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val chooser = stringResource(CoreR.string.share_chooser_title)
    var snackError by remember { mutableStateOf<AppError?>(null) }
    ErrorSnackbarEffect(snackError, snackbar) { snackError = null }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.onFilesPicked(uris.map { it.toString() })
    }
    val pickArchive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.onArchivePicked(it.toString()) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        // Keep write access only for this extraction; the grant is released when the app closes.
        viewModel.onFolderPicked(tree?.toString())
    }
    val save = rememberSaveLauncher(ZIP_MIME) { destination -> destination?.let { viewModel.onSave(it.toString()) } }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ZipEffect.Share -> context.shareFile(effect.uri, effect.mimeType, chooser)
                is ZipEffect.ShowError -> snackError = effect.error
                ZipEffect.PickFolder -> pickFolder.launch(null)
            }
        }
    }
    val actions = remember(viewModel) {
        ZipActions(
            onBack = onBack,
            onMode = viewModel::onMode,
            onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
            onRemoveFile = viewModel::onRemoveFile,
            onArchiveName = viewModel::onArchiveName,
            onCompression = viewModel::onCompression,
            onProtect = viewModel::onProtect,
            onNewPassword = viewModel::onNewPassword,
            onCreate = viewModel::onCreate,
            onSave = {
                val name = (viewModel.state.value.create as? JobState.Success)
                    ?.value?.displayName ?: "archive.zip"
                save.launch(name)
            },
            onShare = viewModel::onShare,
            onStartOver = viewModel::onStartOver,
            onPickArchive = { pickArchive.launch(ZIP_TYPES) },
            onToggleEntry = viewModel::onToggleEntry,
            onSelectAll = viewModel::onSelectAll,
            onExtract = viewModel::onExtract,
            onPasswordEntered = viewModel::onPasswordEntered,
            onPasswordDismissed = viewModel::onPasswordDismissed,
            onExtractDone = viewModel::onExtractDone,
            onCancel = viewModel::onCancel,
        )
    }
    ZipScreen(state, actions, snackbarHost = { SnackbarHost(snackbar) })
}

private const val ZIP_MIME = "application/zip"

/** Some file managers label ZIPs as generic binaries, so those are offered too; the engine checks the content. */
private val ZIP_TYPES = arrayOf(
    ZIP_MIME,
    "application/x-zip-compressed",
    "application/x-zip",
    "application/octet-stream",
)

