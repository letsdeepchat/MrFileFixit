package com.mrfilefixit.feature.files.manager

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mrfilefixit.core.ui.components.BrandChip
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.files.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The Video & Music library: [audio] picks the tab it opens on. */
@Serializable
data class MediaLibraryRoute(val audio: Boolean = false)

enum class LibraryView { ALL, FOLDERS, RECENT }

data class LibraryUiState(
    val hasAccess: Boolean,
    val audio: Boolean,
    val view: LibraryView = LibraryView.FOLDERS,
    /** Null until the first read finished, which shows as loading rather than as an empty library. */
    val shelf: MediaShelf? = null,
    val openFolder: String? = null,
) {
    val folders: List<Pair<String, List<MediaEntry>>> get() = shelf?.folders.orEmpty()

    val shown: List<MediaEntry>
        get() = when {
            openFolder != null -> folders.firstOrNull { it.first == openFolder }?.second.orEmpty()
            view == LibraryView.RECENT -> shelf?.recent.orEmpty()
            else -> shelf?.all.orEmpty()
        }
}

/**
 * The library screen's state. Access and the tab are read before the first frame is drawn, so a phone that has
 * granted access never sees the "turn on access" message flash by, and the kept [MediaIndex] shows at once.
 */
@HiltViewModel
class MediaLibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val index: MediaIndex,
    savedState: SavedStateHandle,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        savedState.toRoute<MediaLibraryRoute>().audio.let { audio ->
            LibraryUiState(
                hasAccess = StorageAccess.granted(context),
                audio = audio,
                shelf = index.shelf(audio).value,
            )
        },
    )
    val state: StateFlow<LibraryUiState> = mutableState.asStateFlow()

    init {
        listOf(true, false).forEach { audio ->
            viewModelScope.launch {
                index.shelf(audio).collect { shelf ->
                    mutableState.update { if (it.audio == audio) it.copy(shelf = shelf) else it }
                }
            }
        }
    }

    /** On every return to the screen: access may have changed in Settings, and files may have been added. */
    fun onResume() {
        mutableState.update { it.copy(hasAccess = StorageAccess.granted(context)) }
        refresh()
    }

    fun onTab(audio: Boolean) {
        mutableState.update { it.copy(audio = audio, openFolder = null, shelf = index.shelf(audio).value) }
        refresh()
    }

    fun onView(view: LibraryView) = mutableState.update { it.copy(view = view, openFolder = null) }

    fun onFolder(folder: String?) = mutableState.update { it.copy(openFolder = folder) }

    private fun refresh() {
        val audio = mutableState.value.audio
        viewModelScope.launch { index.refresh(audio) }
    }
}

@Composable
fun MediaLibraryScreen(
    onBack: () -> Unit,
    onOpenFileManager: () -> Unit,
    viewModel: MediaLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose {}
    }
    BackHandler(enabled = state.openFolder != null) { viewModel.onFolder(null) }
    ToolScaffold(
        title = state.openFolder ?: stringResource(R.string.library_title),
        onBack = { if (state.openFolder != null) viewModel.onFolder(null) else onBack() },
        modifier = Modifier.testTag("media_library"),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = if (state.audio) 1 else 0) {
                Tab(
                    selected = !state.audio,
                    onClick = { viewModel.onTab(false) },
                    text = { Text(stringResource(R.string.library_videos)) },
                    modifier = Modifier.testTag("library_tab_video"),
                )
                Tab(
                    selected = state.audio,
                    onClick = { viewModel.onTab(true) },
                    text = { Text(stringResource(R.string.library_music)) },
                    modifier = Modifier.testTag("library_tab_audio"),
                )
            }
            if (!state.hasAccess) {
                NeedsAccess(onOpenFileManager)
                return@Column
            }
            if (state.openFolder == null) {
                Row(
                    Modifier.padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceS),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
                ) {
                    LibraryView.entries.forEach { view ->
                        BrandChip(
                            selected = state.view == view,
                            onClick = { viewModel.onView(view) },
                            label = { Text(stringResource(view.label)) },
                        )
                    }
                }
            }
            when {
                state.shelf == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.shelf?.all.isNullOrEmpty() -> Box(
                    Modifier.fillMaxSize().padding(Dimens.SpaceL),
                    Alignment.Center,
                ) {
                    Text(
                        stringResource(if (state.audio) R.string.library_no_music else R.string.library_no_videos),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.view == LibraryView.FOLDERS && state.openFolder == null -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.folders, key = { it.first }) { (folder, entries) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = Dimens.MinTouchTarget)
                                .clickable { viewModel.onFolder(folder) }
                                .padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceS),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
                        ) {
                            KindBadge(Icons.Filled.Folder, FileKind.FOLDER.tint)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    folder,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    pluralStringResource(R.plurals.files_items, entries.size, entries.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
                else -> {
                    val shown = state.shown
                    LazyColumn(Modifier.fillMaxSize().testTag("library_items")) {
                        items(shown, key = { it.uri.toString() }) { entry ->
                            FileRow(
                                item = entry.item,
                                selected = false,
                                starred = false,
                                durationMs = entry.durationMs,
                                onClick = {
                                    val mime = if (state.audio) "audio/*" else "video/*"
                                    scope.launch {
                                        FileOpener.play(context, shown.map(MediaEntry::uri), shown.indexOf(entry), mime)
                                    }
                                },
                                trim = {
                                    val mime = if (state.audio) "audio/*" else "video/*"
                                    FileOpener.trim(context, entry.uri, mime)
                                },
                                onLongClick = {},
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedsAccess(onOpenFileManager: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(Dimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
    ) {
        Text(stringResource(R.string.library_needs_access), style = MaterialTheme.typography.bodyMedium)
        com.mrfilefixit.core.ui.components.PrimaryActionButton(
            text = stringResource(R.string.files_access_button),
            onClick = onOpenFileManager,
        )
    }
}

private val LibraryView.label: Int
    get() = when (this) {
        LibraryView.ALL -> R.string.library_all
        LibraryView.FOLDERS -> R.string.library_folders
        LibraryView.RECENT -> R.string.library_recent
    }
