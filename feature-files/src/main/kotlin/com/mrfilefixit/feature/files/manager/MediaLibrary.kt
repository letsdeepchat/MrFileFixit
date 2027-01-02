package com.mrfilefixit.feature.files.manager

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** The Video & Music library: [audio] picks the tab it opens on. */
@Serializable
data class MediaLibraryRoute(val audio: Boolean = false)

/** One video or song in the library. */
data class MediaEntry(val uri: Uri, val item: FileItem, val folder: String)

enum class LibraryView { ALL, FOLDERS, RECENT }

data class LibraryUiState(
    val hasAccess: Boolean = false,
    val loading: Boolean = false,
    val audio: Boolean = false,
    val view: LibraryView = LibraryView.FOLDERS,
    val entries: List<MediaEntry> = emptyList(),
    val openFolder: String? = null,
) {
    /** Folder name to its items, folders by name. */
    val folders: List<Pair<String, List<MediaEntry>>>
        get() = entries.groupBy { it.folder }.toList().sortedWith { a, b -> FileRules.naturalCompare(a.first, b.first) }

    val shown: List<MediaEntry>
        get() = when {
            openFolder != null -> entries.filter { it.folder == openFolder }
                .sortedWith { a, b -> FileRules.naturalCompare(a.item.name, b.item.name) }
            view == LibraryView.RECENT -> entries.sortedByDescending { it.item.modifiedMillis }.take(RECENT_COUNT)
            else -> entries.sortedWith { a, b -> FileRules.naturalCompare(a.item.name, b.item.name) }
        }

    private companion object {
        const val RECENT_COUNT = 100
    }
}

/** Every video or song MediaStore knows about (the app has all-files access while this is shown). */
@HiltViewModel
class MediaLibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val mutableState = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = mutableState.asStateFlow()

    fun start(audio: Boolean, granted: Boolean) {
        val changed = audio != mutableState.value.audio || granted != mutableState.value.hasAccess
        mutableState.update { it.copy(audio = audio, hasAccess = granted) }
        if (granted && (changed || mutableState.value.entries.isEmpty())) load()
    }

    fun onTab(audio: Boolean) {
        mutableState.update { it.copy(audio = audio, openFolder = null, entries = emptyList()) }
        load()
    }

    fun onView(view: LibraryView) = mutableState.update { it.copy(view = view, openFolder = null) }

    fun onFolder(folder: String?) = mutableState.update { it.copy(openFolder = folder) }

    private fun load() {
        val audio = mutableState.value.audio
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true) }
            val entries = withContext(dispatchers.io) { query(audio) }
            mutableState.update { it.copy(entries = entries, loading = false) }
        }
    }

    // Lint misses the close: every cursor here is closed by use {}.
    @SuppressLint("Recycle")
    private fun query(audio: Boolean): List<MediaEntry> {
        val collection = if (audio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )
        val out = mutableListOf<MediaEntry>()
        runCatching {
            context.contentResolver.query(collection, projection, "${MediaStore.MediaColumns.SIZE} > 0", null, null)
                ?.use { c ->
                    while (c.moveToNext() && out.size < LIMIT) {
                        val path = c.getString(1) ?: continue
                        val name = c.getString(2) ?: path.substringAfterLast('/')
                        val item = FileItem(path, name, false, c.getLong(COL_SIZE), c.getLong(COL_DATE) * MS_PER_SECOND)
                        val folder = path.substringBeforeLast('/').substringAfterLast('/')
                        out += MediaEntry(ContentUris.withAppendedId(collection, c.getLong(0)), item, folder)
                    }
                }
        }
        return out
    }

    private companion object {
        const val LIMIT = 10_000
        const val MS_PER_SECOND = 1000L
    }
}

@Composable
fun MediaLibraryScreen(
    route: MediaLibraryRoute,
    onBack: () -> Unit,
    onOpenFileManager: () -> Unit,
    viewModel: MediaLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var first by rememberSaveable { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        viewModel.start(if (first) route.audio else viewModel.state.value.audio, StorageAccess.granted(context))
        first = false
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
                        FilterChip(
                            selected = state.view == view,
                            onClick = { viewModel.onView(view) },
                            label = { Text(stringResource(view.label)) },
                        )
                    }
                }
            }
            when {
                state.loading && state.entries.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(Dimens.SpaceL), Alignment.Center) {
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
                                onClick = {
                                    val index = shown.indexOf(entry)
                                    FileOpener.play(
                                        context,
                                        shown.map(MediaEntry::uri),
                                        index,
                                        if (state.audio) "audio/*" else "video/*",
                                    )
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

private const val COL_SIZE = 3
private const val COL_DATE = 4
