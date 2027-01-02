package com.mrfilefixit.feature.files.manager

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.mrfilefixit.core.domain.dispatchers.DispatcherProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the File Manager is. */
sealed interface Place {
    data object Home : Place

    data class Category(val category: FileCategory) : Place

    data class Folder(val path: String, val root: String) : Place

    data object Starred : Place

    data object Recent : Place

    data object Safe : Place

    data class Search(val root: String) : Place
}

/** Files waiting to be pasted, from Copy or Move. */
data class Clipboard(val paths: List<String>, val move: Boolean)

/** One-off messages the screen shows as a snackbar. */
sealed interface ManagerEvent {
    data class Done(val action: Action, val count: Int, val failed: Int) : ManagerEvent

    data object RenameFailed : ManagerEvent

    data object FolderFailed : ManagerEvent

    data object WrongPin : ManagerEvent

    enum class Action { COPY, MOVE, DELETE, SAFE_IN, SAFE_OUT, ZIP, UNZIP }
}

data class ManagerUiState(
    val hasAccess: Boolean = false,
    val stack: List<Place> = listOf(Place.Home),
    val items: List<FileItem> = emptyList(),
    val loading: Boolean = false,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val summaries: Map<FileCategory, CategorySummary> = emptyMap(),
    val recentPreview: List<FileItem> = emptyList(),
    val starred: Set<String> = emptySet(),
    val sort: SortOrder = SortOrder(),
    val showHidden: Boolean = false,
    val selection: Set<String> = emptySet(),
    val clipboard: Clipboard? = null,
    val query: String = "",
    val busy: Float? = null,
    val safeHasPin: Boolean = false,
    val safeUnlocked: Boolean = false,
) {
    val place: Place get() = stack.last()
    val selecting: Boolean get() = selection.isNotEmpty()

    /** Paste is offered only inside a real folder that is not one of the files being pasted. */
    val canPasteHere: Boolean
        get() {
            val folder = place as? Place.Folder ?: return false
            val clip = clipboard ?: return false
            return clip.paths.none { FileRules.isSameOrInside(folder.path, it) }
        }

    override fun toString(): String = "ManagerUiState(place=${place::class.simpleName}, items=${items.size})"
}

/** Items in the chosen order; MediaStore lists such as Recent keep their newest-first order. */
internal fun arrange(items: List<FileItem>, place: Place, sort: SortOrder): List<FileItem> = when {
    place == Place.Recent -> items
    place is Place.Category && sort == SortOrder() -> items
    else -> items.sortedWith(FileRules.comparator(sort))
}

@HiltViewModel
@Suppress("TooManyFunctions") // One screen, many small user actions.
class FileManagerViewModel @Inject constructor(
    private val repository: FileRepository,
    private val store: ManagerStore,
    private val safe: SafeFolder,
    private val archives: ArchiveActions,
    private val dispatchers: DispatcherProvider,
    @ApplicationContext context: Context,
    savedState: SavedStateHandle,
) : ViewModel() {
    // Access and the first place are known before the first frame, so neither the access page nor the File Manager
    // home flashes by on the way to a category opened from Home.
    private val mutableState = MutableStateFlow(
        ManagerUiState(
            hasAccess = StorageAccess.granted(context),
            stack = listOfNotNull(Place.Home, startPlace(savedState.toRoute<FileManagerRoute>())),
            loading = true,
        ),
    )
    val state: StateFlow<ManagerUiState> = mutableState.asStateFlow()
    private val eventChannel = Channel<ManagerEvent>(Channel.BUFFERED)
    val events: Flow<ManagerEvent> = eventChannel.receiveAsFlow()
    private var loadJob: Job? = null
    private var started = false

    init {
        viewModelScope.launch {
            combine(store.starred, store.sort, store.showHidden) { starred, sort, hidden ->
                Triple(starred, sort, hidden)
            }
                .collect { (starred, sort, hidden) ->
                    val before = mutableState.value
                    mutableState.update { it.copy(starred = starred, sort = sort, showHidden = hidden) }
                    val now = mutableState.value
                    if (hidden != before.showHidden || sort != before.sort || now.place == Place.Starred) reload()
                }
        }
        viewModelScope.launch { mutableState.update { it.copy(safeHasPin = safe.hasPin()) } }
    }

    private fun startPlace(route: FileManagerRoute): Place? {
        val category = FileCategory.entries.firstOrNull { it.name == route.category }
        return when (category) {
            null -> null
            FileCategory.DOWNLOADS -> Place.Folder(repository.downloadsDir, repository.primaryRoot)
            else -> Place.Category(category)
        }
    }

    /** Called on start and whenever the screen comes back (the user may have just granted access). */
    fun onAccessChecked(granted: Boolean) {
        val changed = granted != mutableState.value.hasAccess || !started
        started = true
        mutableState.update { it.copy(hasAccess = granted) }
        viewModelScope.launch {
            val volumes = withContext(dispatchers.io) { repository.volumes() }
            mutableState.update { it.copy(volumes = volumes) }
        }
        if (granted && (changed || mutableState.value.place == Place.Home)) reload()
    }

    fun open(place: Place) {
        mutableState.update {
            it.copy(stack = it.stack + place, selection = emptySet(), query = "", items = emptyList())
        }
        reload()
    }

    /** Opens a storage volume's root, or a folder path directly (from Home shortcuts). */
    fun openFolder(path: String, root: String = rootOf(path)) = open(Place.Folder(path, root))

    fun openCategory(category: FileCategory) {
        if (category == FileCategory.DOWNLOADS) openFolder(repository.downloadsDir) else open(Place.Category(category))
    }

    /** Back inside the manager; false when already at the File Manager home (the screen then closes). */
    fun back(): Boolean {
        val s = mutableState.value
        return when {
            s.selecting -> {
                clearSelection()
                true
            }
            s.stack.size > 1 -> {
                val popped = s.place
                mutableState.update {
                    it.copy(
                        stack = it.stack.dropLast(1),
                        items = emptyList(),
                        query = "",
                        safeUnlocked = it.safeUnlocked && popped != Place.Safe,
                    )
                }
                reload()
                true
            }
            else -> false
        }
    }

    /** Jumps to a breadcrumb: the folder [path] inside the current volume. */
    fun openCrumb(path: String) {
        val folder = mutableState.value.place as? Place.Folder ?: return
        mutableState.update { s ->
            val trimmed = s.stack.dropLastWhile { it is Place.Folder && it.path != path && it.path.startsWith(path) }
            val stack = if (trimmed.lastOrNull() is Place.Folder && (trimmed.last() as Place.Folder).path == path) {
                trimmed
            } else {
                trimmed + Place.Folder(path, folder.root)
            }
            s.copy(stack = stack, selection = emptySet(), items = emptyList())
        }
        reload()
    }

    fun reload() {
        val s = mutableState.value
        if (!s.hasAccess) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(loading = true) }
            when (val place = s.place) {
                Place.Home -> {
                    val summaries = repository.summaries()
                    val recent = repository.recent(limit = RECENT_PREVIEW)
                    val volumes = withContext(dispatchers.io) { repository.volumes() }
                    mutableState.update { it.copy(summaries = summaries, recentPreview = recent, volumes = volumes) }
                }
                is Place.Category -> setItems(repository.category(place.category))
                is Place.Folder -> setItems(repository.list(place.path, s.showHidden))
                Place.Starred -> setItems(repository.items(s.starred))
                Place.Recent -> setItems(repository.recent())
                Place.Safe -> if (s.safeUnlocked) setItems(safe.list()) else setItems(emptyList())
                is Place.Search -> setItems(repository.search(place.root, s.query))
            }
            mutableState.update { it.copy(loading = false) }
        }
    }

    /** Sorts off the main thread: a folder can hold thousands of files. */
    private suspend fun setItems(items: List<FileItem>) {
        val now = mutableState.value
        val sorted = withContext(dispatchers.default) { arrange(items, now.place, now.sort) }
        mutableState.update { it.copy(items = sorted) }
    }

    fun onQuery(text: String) {
        mutableState.update { it.copy(query = text) }
        if (mutableState.value.place is Place.Search) reload()
    }

    fun startSearch() {
        val root = (mutableState.value.place as? Place.Folder)?.path ?: repository.primaryRoot
        open(Place.Search(root))
    }

    fun onSort(order: SortOrder) = viewModelScope.launch { store.setSort(order) }

    fun onShowHidden(show: Boolean) = viewModelScope.launch { store.setShowHidden(show) }

    fun toggleSelect(path: String) = mutableState.update {
        it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path)
    }

    fun selectAll() = mutableState.update { it.copy(selection = it.items.map(FileItem::path).toSet()) }

    fun clearSelection() = mutableState.update { it.copy(selection = emptySet()) }

    fun star(paths: Collection<String>, starred: Boolean) = viewModelScope.launch {
        store.setStarred(paths, starred)
        clearSelection()
    }

    fun copySelection(move: Boolean) = mutableState.update {
        it.copy(clipboard = Clipboard(it.selection.toList(), move), selection = emptySet())
    }

    fun cancelPaste() = mutableState.update { it.copy(clipboard = null) }

    fun paste() {
        val s = mutableState.value
        val folder = s.place as? Place.Folder ?: return
        val clip = s.clipboard ?: return
        runBusy(if (clip.move) ManagerEvent.Action.MOVE else ManagerEvent.Action.COPY) { progress ->
            val result = repository.transfer(clip.paths, folder.path, clip.move, progress)
            if (clip.move) {
                clip.paths.zip(result.changedPaths.filterIndexed { i, _ -> i % 2 == 0 })
                    .forEach { (from, to) -> store.movedStar(from, to) }
            }
            mutableState.update { it.copy(clipboard = null) }
            result
        }
    }

    fun delete(paths: List<String>) = runBusy(ManagerEvent.Action.DELETE) {
        val result = repository.delete(paths)
        store.setStarred(paths, starred = false)
        result
    }

    fun rename(path: String, name: String) = viewModelScope.launch {
        val renamed = repository.rename(path, name)
        if (renamed == null) {
            eventChannel.send(ManagerEvent.RenameFailed)
        } else {
            store.movedStar(path, renamed)
        }
        clearSelection()
        reload()
    }

    fun createFolder(name: String) {
        val folder = mutableState.value.place as? Place.Folder ?: return
        viewModelScope.launch {
            if (!repository.createFolder(folder.path, name)) eventChannel.send(ManagerEvent.FolderFailed)
            reload()
        }
    }

    fun compress(paths: List<String>, name: String) {
        val folder = (mutableState.value.place as? Place.Folder)?.path ?: repository.downloadsDir
        runBusy(ManagerEvent.Action.ZIP) { progress -> archives.zip(paths, folder, name, progress) }
    }

    fun extract(path: String) {
        runBusy(ManagerEvent.Action.UNZIP) { progress -> archives.unzip(path, progress) }
    }

    // Safe Folder

    fun setSafePin(pin: String) = viewModelScope.launch {
        safe.setPin(pin)
        mutableState.update { it.copy(safeHasPin = true, safeUnlocked = true) }
        reload()
    }

    fun unlockSafe(pin: String) = viewModelScope.launch {
        if (safe.checkPin(pin)) {
            unlockedSafe()
        } else {
            eventChannel.send(ManagerEvent.WrongPin)
        }
    }

    /** After a fingerprint or face unlock. */
    fun unlockedSafe() {
        mutableState.update { it.copy(safeUnlocked = true) }
        reload()
    }

    suspend fun biometricEnabled(): Boolean = store.biometricEnabled()

    fun setBiometric(enabled: Boolean) = viewModelScope.launch { store.setBiometric(enabled) }

    fun moveToSafe(paths: List<String>) = runBusy(ManagerEvent.Action.SAFE_IN) {
        val result = safe.moveIn(paths)
        store.setStarred(paths, starred = false)
        result
    }

    fun moveOutOfSafe(paths: List<String>) = runBusy(ManagerEvent.Action.SAFE_OUT) { safe.moveOut(paths) }

    private fun runBusy(action: ManagerEvent.Action, block: suspend ((Float) -> Unit) -> OperationResult) {
        viewModelScope.launch {
            mutableState.update { it.copy(busy = 0f, selection = emptySet()) }
            val result = block { p -> mutableState.update { it.copy(busy = p) } }
            mutableState.update { it.copy(busy = null) }
            eventChannel.send(ManagerEvent.Done(action, result.done, result.failed))
            reload()
        }
    }

    private fun rootOf(path: String): String =
        mutableState.value.volumes
            .map { it.path }
            .filter { FileRules.isSameOrInside(path, it) }
            .maxByOrNull { it.length }
            ?: repository.primaryRoot

    val primaryRoot: String get() = repository.primaryRoot

    suspend fun mediaUri(path: String, video: Boolean) = repository.mediaUri(path, video)

    private companion object {
        const val RECENT_PREVIEW = 12
    }
}
