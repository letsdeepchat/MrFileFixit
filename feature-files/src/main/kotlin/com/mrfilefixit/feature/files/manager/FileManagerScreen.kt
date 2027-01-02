package com.mrfilefixit.feature.files.manager

import android.content.ActivityNotFoundException
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.core.ui.components.IconBadge
import com.mrfilefixit.core.ui.components.PrimaryActionButton
import com.mrfilefixit.core.ui.components.SectionCard
import com.mrfilefixit.core.ui.components.SectionHeader
import com.mrfilefixit.core.ui.components.ToolScaffold
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.feature.files.R
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * The File Manager, opened from Home. [category] or [folder] opens straight into a category or folder (Home's quick
 * shortcuts); [place] "starred", "safe" or "recent" opens that collection.
 */
@Serializable
data class FileManagerRoute(val category: String? = null, val folder: String? = null, val place: String? = null)

@Composable
fun FileManagerScreen(route: FileManagerRoute, onBack: () -> Unit, viewModel: FileManagerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var started by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.onAccessChecked(StorageAccess.granted(context))
        onPauseOrDispose {}
    }
    LaunchedEffect(state.hasAccess) {
        if (!state.hasAccess || started) return@LaunchedEffect
        started = true
        route.category
            ?.let { name -> FileCategory.entries.firstOrNull { it.name == name } }
            ?.let(viewModel::openCategory)
        route.folder?.let { viewModel.openFolder(if (it == ROOT) viewModel.primaryRoot else it) }
        when (route.place) {
            PLACE_STARRED -> viewModel.open(Place.Starred)
            PLACE_SAFE -> viewModel.open(Place.Safe)
            PLACE_RECENT -> viewModel.open(Place.Recent)
        }
    }
    BackHandler { if (!viewModel.back()) onBack() }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> snackbar.showSnackbar(event.message(resources)) }
    }
    if (!state.hasAccess) {
        AccessGate(onBack = onBack)
        return
    }
    when (state.place) {
        Place.Home -> ManagerHome(state, viewModel, onBack, snackbar)
        Place.Safe -> if (state.safeUnlocked) FileList(state, viewModel, snackbar) else SafeLock(state, viewModel)
        else -> FileList(state, viewModel, snackbar)
    }
}

/** Explains why the File Manager needs all-files access and opens the system page (or asks, on Android 8 to 10). */
@Composable
private fun AccessGate(onBack: () -> Unit) {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    ToolScaffold(title = stringResource(R.string.files_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Dimens.CardMaxWidth)
                    .padding(Dimens.ScreenPadding)
                    .testTag("files_access"),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
            ) {
                SectionCard(Modifier.fillMaxWidth()) {
                    IconBadge(Icons.Filled.PhoneAndroid)
                    Text(
                        stringResource(R.string.files_access_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(stringResource(R.string.files_access_body), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.files_access_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryActionButton(
                        text = stringResource(R.string.files_access_button),
                        onClick = {
                            if (StorageAccess.usesSettingsPage) {
                                try {
                                    context.startActivity(StorageAccess.settingsIntent(context))
                                } catch (_: ActivityNotFoundException) {
                                    StorageAccess.settingsListIntent()
                                        ?.let { runCatching { context.startActivity(it) } }
                                }
                            } else {
                                legacy.launch(StorageAccess.legacyPermissions)
                            }
                        },
                        modifier = Modifier.testTag("files_access_button"),
                    )
                }
            }
        }
    }
}

@Composable
private fun ManagerHome(
    state: ManagerUiState,
    viewModel: FileManagerViewModel,
    onBack: () -> Unit,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    ToolScaffold(
        title = stringResource(R.string.files_title),
        onBack = onBack,
        modifier = Modifier.testTag("files_home"),
        actions = {
            IconButton(onClick = viewModel::startSearch) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.files_search))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(TILE_MIN),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(Dimens.ScreenPadding),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionCard(Modifier.fillMaxWidth().testTag("files_storage")) {
                    state.volumes.forEach { volume ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.openFolder(volume.path, volume.path) }
                                .padding(vertical = Dimens.SpaceXs),
                        ) {
                            KindBadge(
                                if (volume.removable) Icons.Filled.SdStorage else Icons.Filled.PhoneAndroid,
                                FileKind.FOLDER.tint,
                            )
                            StorageBar(volume, Modifier.weight(1f).padding(horizontal = Dimens.SpaceM))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader(stringResource(R.string.files_categories)) }
            items(FileCategory.entries) { category ->
                val summary = state.summaries[category]
                CategoryTile(category, summary, Modifier.testTag("files_cat_${category.name.lowercase()}")) {
                    viewModel.openCategory(category)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeader(stringResource(R.string.files_collections)) }
            item {
                CollectionTile(
                    Icons.Filled.Star,
                    stringResource(R.string.files_starred),
                    state.starred.size.toString(),
                ) {
                    viewModel.open(Place.Starred)
                }
            }
            item {
                CollectionTile(
                    Icons.Filled.Lock,
                    stringResource(R.string.files_safe),
                    null,
                    Modifier.testTag("files_safe"),
                ) {
                    viewModel.open(Place.Safe)
                }
            }
            item {
                CollectionTile(Icons.Filled.History, stringResource(R.string.files_recent), null) {
                    viewModel.open(Place.Recent)
                }
            }
            if (state.recentPreview.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(stringResource(R.string.files_recent_files))
                }
                items(state.recentPreview.take(RECENT_ON_HOME), span = { GridItemSpan(maxLineSpan) }) { item ->
                    FileRow(
                        item = item,
                        selected = false,
                        starred = item.path in state.starred,
                        onClick = { openItem(context, item, viewModel, state) },
                        onLongClick = {},
                    )
                }
            }
            if (state.loading && state.summaries.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(Dimens.SpaceL), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(category: FileCategory, summary: CategorySummary?, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = TILE_HEIGHT),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(Dimens.SpaceM), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            KindBadge(category.icon, category.tint)
            Text(
                stringResource(category.label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                summary?.let {
                    pluralStringResource(R.plurals.files_items, it.count, it.count) + " · " +
                        android.text.format.Formatter.formatShortFileSize(context, it.bytes)
                } ?: "…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun CollectionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    detail: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = Dimens.MinTouchTarget),
        shape = RoundedCornerShape(Dimens.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.padding(Dimens.SpaceM),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
        ) {
            IconBadge(icon, size = Dimens.IconBadgeSmall)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** What an open dialog is about. */
private sealed interface ManagerDialog {
    data class Rename(val item: FileItem) : ManagerDialog

    data object NewFolder : ManagerDialog

    data class Compress(val paths: List<String>) : ManagerDialog

    data class Delete(val paths: List<String>) : ManagerDialog

    data class Details(val item: FileItem) : ManagerDialog

    data object Sort : ManagerDialog
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun FileList(state: ManagerUiState, viewModel: FileManagerViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<ManagerDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    val place = state.place
    val title = when (place) {
        is Place.Category -> stringResource(place.category.label)
        is Place.Folder -> if (place.path == place.root) {
            state.volumes.firstOrNull { it.path == place.root }?.label ?: File(place.path).name
        } else {
            File(place.path).name
        }
        Place.Starred -> stringResource(R.string.files_starred)
        Place.Recent -> stringResource(R.string.files_recent)
        Place.Safe -> stringResource(R.string.files_safe)
        is Place.Search -> stringResource(R.string.files_search)
        Place.Home -> stringResource(R.string.files_title)
    }
    val selectedItems = state.items.filter { it.path in state.selection }
    ToolScaffold(
        title = if (state.selecting) {
            pluralStringResource(R.plurals.files_selected, state.selection.size, state.selection.size)
        } else {
            title
        },
        onBack = { viewModel.back() },
        modifier = Modifier.testTag("files_list"),
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            if (state.selecting) {
                SelectionActions(state, selectedItems, viewModel, onDialog = { dialog = it })
            } else {
                if (place !is Place.Search && place != Place.Safe) {
                    IconButton(onClick = viewModel::startSearch) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.files_search))
                    }
                }
                IconButton(onClick = { dialog = ManagerDialog.Sort }, modifier = Modifier.testTag("files_sort")) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.files_sort))
                }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("files_menu")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.files_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (place is Place.Folder) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_new_folder)) },
                                leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                                onClick = {
                                    menu = false
                                    dialog = ManagerDialog.NewFolder
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_select_all)) },
                            leadingIcon = { Icon(Icons.Filled.SelectAll, null) },
                            onClick = {
                                menu = false
                                viewModel.selectAll()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_show_hidden)) },
                            trailingIcon = { Switch(checked = state.showHidden, onCheckedChange = null) },
                            onClick = {
                                menu = false
                                viewModel.onShowHidden(!state.showHidden)
                            },
                        )
                    }
                }
            }
        },
        bottomBar = {
            Column {
                state.busy?.let { BusyBar(it) }
                if (state.clipboard != null) PasteBar(state, viewModel)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (place is Place.Search) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQuery,
                    placeholder = { Text(stringResource(R.string.files_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceS)
                        .testTag("files_search_field"),
                )
            }
            if (place is Place.Folder) Breadcrumbs(place, state, viewModel)
            if (place == Place.Safe) {
                Text(
                    stringResource(R.string.files_safe_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceS),
                )
            }
            val items = state.sorted
            when {
                state.loading && items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                items.isEmpty() -> Box(
                    Modifier.fillMaxSize().padding(Dimens.SpaceL),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(
                            when (place) {
                                is Place.Search ->
                                    if (state.query.isBlank()) R.string.files_search_hint else R.string.files_no_results
                                Place.Starred -> R.string.files_starred_empty
                                Place.Safe -> R.string.files_safe_empty
                                else -> R.string.files_empty
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyColumn(Modifier.fillMaxSize().testTag("files_items")) {
                    items(items, key = { it.path }) { item ->
                        FileRow(
                            item = item,
                            selected = item.path in state.selection,
                            starred = item.path in state.starred,
                            onClick = {
                                if (state.selecting) {
                                    viewModel.toggleSelect(item.path)
                                } else {
                                    openItem(context, item, viewModel, state)
                                }
                            },
                            onLongClick = { viewModel.toggleSelect(item.path) },
                        )
                        HorizontalDivider(Modifier.padding(start = DIVIDER_INSET))
                    }
                }
            }
        }
    }
    dialog?.let { shown ->
        ManagerDialogs(shown, state, viewModel, onDismiss = { dialog = null })
    }
}

@Composable
private fun SelectionActions(
    state: ManagerUiState,
    selected: List<FileItem>,
    viewModel: FileManagerViewModel,
    onDialog: (ManagerDialog) -> Unit,
) {
    val context = LocalContext.current
    var more by remember { mutableStateOf(false) }
    val paths = state.selection.toList()
    val inSafe = state.place == Place.Safe
    IconButton(onClick = { FileOpener.share(context, selected) }) {
        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.files_share))
    }
    if (!inSafe) {
        IconButton(onClick = { viewModel.copySelection(move = false) }, modifier = Modifier.testTag("files_copy")) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.files_copy))
        }
        IconButton(onClick = { viewModel.copySelection(move = true) }, modifier = Modifier.testTag("files_move")) {
            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = stringResource(R.string.files_move))
        }
    }
    IconButton(onClick = { onDialog(ManagerDialog.Delete(paths)) }, modifier = Modifier.testTag("files_delete")) {
        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.files_delete))
    }
    Box {
        IconButton(onClick = { more = true }, modifier = Modifier.testTag("files_selection_more")) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.files_more))
        }
        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
            fun pick(action: () -> Unit) {
                more = false
                action()
            }
            val allStarred = paths.all { it in state.starred }
            if (!inSafe) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (allStarred) R.string.files_unstar else R.string.files_star)) },
                    leadingIcon = { Icon(if (allStarred) Icons.Filled.StarBorder else Icons.Filled.Star, null) },
                    onClick = { pick { viewModel.star(paths, !allStarred) } },
                )
            }
            selected.singleOrNull()?.let { item ->
                if (!inSafe) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.files_rename)) },
                        onClick = { pick { onDialog(ManagerDialog.Rename(item)) } },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.files_details)) },
                    onClick = { pick { onDialog(ManagerDialog.Details(item)) } },
                )
                if (item.kind == FileKind.ARCHIVE && item.extension == "zip" && !inSafe) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.files_extract_here)) },
                        onClick = { pick { viewModel.extract(item.path) } },
                    )
                }
            }
            if (!inSafe) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.files_compress)) },
                    onClick = { pick { onDialog(ManagerDialog.Compress(paths)) } },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.files_to_safe)) },
                    leadingIcon = { Icon(Icons.Filled.Lock, null) },
                    onClick = { pick { viewModel.moveToSafe(paths) } },
                )
            } else {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.files_out_of_safe)) },
                    onClick = { pick { viewModel.moveOutOfSafe(paths) } },
                )
            }
        }
    }
}

@Composable
private fun PasteBar(state: ManagerUiState, viewModel: FileManagerViewModel) {
    val clip = state.clipboard ?: return
    Card(
        modifier = Modifier.fillMaxWidth().padding(Dimens.SpaceS).testTag("files_paste_bar"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(horizontal = Dimens.SpaceM), verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(
                    if (clip.move) R.plurals.files_moving else R.plurals.files_copying,
                    clip.paths.size,
                    clip.paths.size,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = viewModel::cancelPaste) {
                Icon(Icons.Filled.Close, null)
                Text(stringResource(R.string.files_cancel))
            }
            TextButton(
                onClick = viewModel::paste,
                enabled = state.canPasteHere,
                modifier = Modifier.testTag("files_paste"),
            ) {
                Icon(Icons.Filled.ContentPaste, null)
                Text(stringResource(R.string.files_paste_here))
            }
        }
    }
}

@Composable
private fun Breadcrumbs(place: Place.Folder, state: ManagerUiState, viewModel: FileManagerViewModel) {
    val rootLabel = state.volumes.firstOrNull { it.path == place.root }?.label ?: File(place.root).name
    val parts = FileRules.crumbs(place.path, place.root)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Dimens.SpaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { viewModel.openCrumb(place.root) }) { Text(rootLabel, maxLines = 1) }
        var path = place.root.trimEnd('/')
        parts.forEach { part ->
            path = "$path/$part"
            val target = path
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { viewModel.openCrumb(target) }) { Text(part, maxLines = 1) }
        }
    }
}

@Composable
private fun ManagerDialogs(
    dialog: ManagerDialog,
    state: ManagerUiState,
    viewModel: FileManagerViewModel,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        is ManagerDialog.Rename -> NameDialog(R.string.files_rename, dialog.item.name, onDismiss) {
            viewModel.rename(dialog.item.path, it)
        }
        ManagerDialog.NewFolder -> NameDialog(R.string.files_new_folder, "", onDismiss) { viewModel.createFolder(it) }
        is ManagerDialog.Compress -> NameDialog(
            R.string.files_compress,
            File(dialog.paths.first()).nameWithoutExtension.ifBlank { "archive" } + ".zip",
            onDismiss,
        ) { viewModel.compress(dialog.paths, it) }
        is ManagerDialog.Delete -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(pluralStringResource(R.plurals.files_delete_title, dialog.paths.size, dialog.paths.size)) },
            text = { Text(stringResource(R.string.files_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismiss()
                        viewModel.delete(dialog.paths)
                    },
                    modifier = Modifier.testTag("files_delete_confirm"),
                ) { Text(stringResource(R.string.files_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.files_cancel)) } },
        )
        is ManagerDialog.Details -> DetailsDialog(dialog.item, onDismiss)
        ManagerDialog.Sort -> SortDialog(state.sort, onPick = viewModel::onSort, onDismiss = onDismiss)
    }
}

/** Asks for a name. Opens ready to type with the name selected, but not its extension, so typing keeps that. */
@Composable
private fun NameDialog(title: Int, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val dot = initial.lastIndexOf('.')
        mutableStateOf(TextFieldValue(initial, TextRange(0, if (dot > 0) dot else initial.length)))
    }
    val valid = FileRules.sanitizeName(field.text) != null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                label = { Text(stringResource(R.string.files_name)) },
                modifier = Modifier.focusRequester(focus).testTag("files_name_field"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm(field.text)
                },
                enabled = valid,
                modifier = Modifier.testTag("files_name_ok"),
            ) { Text(stringResource(R.string.files_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.files_cancel)) } },
    )
}

@Composable
private fun DetailsDialog(item: FileItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val rows = listOfNotNull(
        R.string.files_name to item.name,
        R.string.files_location to (File(item.path).parent ?: ""),
        if (item.isDirectory) null else R.string.files_size to Formatter.formatFileSize(context, item.sizeBytes),
        if (item.isDirectory) null else R.string.files_type to FileRules.mimeOf(item.name),
        R.string.files_modified to DateFormat.getMediumDateFormat(context).format(item.modifiedMillis) +
            " " + android.text.format.DateFormat.getTimeFormat(context).format(item.modifiedMillis),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
                rows.forEach { (label, value) ->
                    Column {
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.files_ok)) } },
    )
}

@Composable
private fun SortDialog(current: SortOrder, onPick: (SortOrder) -> Unit, onDismiss: () -> Unit) {
    val fields = listOf(
        SortField.NAME to R.string.files_sort_name,
        SortField.DATE to R.string.files_sort_date,
        SortField.SIZE to R.string.files_sort_size,
        SortField.TYPE to R.string.files_sort_type,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_sort)) },
        text = {
            Column {
                fields.forEach { (field, label) ->
                    ChoiceRow(stringResource(label), current.field == field) { onPick(current.copy(field = field)) }
                }
                HorizontalDivider(Modifier.padding(vertical = Dimens.SpaceS))
                ChoiceRow(stringResource(R.string.files_sort_ascending), current.ascending) {
                    onPick(current.copy(ascending = true))
                }
                ChoiceRow(stringResource(R.string.files_sort_descending), !current.ascending) {
                    onPick(current.copy(ascending = false))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.files_ok)) } },
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.MinTouchTarget)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = Dimens.SpaceS))
    }
}

/** Folders open in place; media plays with the rest of its folder as the queue; everything else opens in a viewer. */
private fun openItem(
    context: android.content.Context,
    item: FileItem,
    viewModel: FileManagerViewModel,
    state: ManagerUiState,
) {
    when {
        item.isDirectory ->
            viewModel.openFolder(item.path, (state.place as? Place.Folder)?.root ?: viewModel.primaryRoot)
        item.kind == FileKind.AUDIO || item.kind == FileKind.VIDEO -> {
            val siblings = state.sorted.filter { it.kind == item.kind }.ifEmpty { listOf(item) }
            val uris = siblings.mapNotNull { FileOpener.uriFor(context, it.path) }
            val start = siblings.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
            if (!FileOpener.play(context, uris, start.coerceAtMost(uris.lastIndex), FileRules.mimeOf(item.name))) {
                Toast.makeText(context, R.string.files_cannot_open, Toast.LENGTH_SHORT).show()
            }
        }
        else -> if (!FileOpener.open(context, item)) {
            Toast.makeText(context, R.string.files_cannot_open, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun ManagerEvent.message(resources: android.content.res.Resources): String = when (this) {
    ManagerEvent.RenameFailed -> resources.getString(R.string.files_rename_failed)
    ManagerEvent.FolderFailed -> resources.getString(R.string.files_folder_failed)
    ManagerEvent.WrongPin -> resources.getString(R.string.files_wrong_pin)
    is ManagerEvent.Done -> {
        val done = when (action) {
            ManagerEvent.Action.COPY -> resources.getQuantityString(R.plurals.files_done_copy, count, count)
            ManagerEvent.Action.MOVE -> resources.getQuantityString(R.plurals.files_done_move, count, count)
            ManagerEvent.Action.DELETE -> resources.getQuantityString(R.plurals.files_done_delete, count, count)
            ManagerEvent.Action.SAFE_IN -> resources.getQuantityString(R.plurals.files_done_safe_in, count, count)
            ManagerEvent.Action.SAFE_OUT -> resources.getQuantityString(R.plurals.files_done_safe_out, count, count)
            ManagerEvent.Action.ZIP -> resources.getString(R.string.files_done_zip)
            ManagerEvent.Action.UNZIP -> resources.getQuantityString(R.plurals.files_done_unzip, count, count)
        }
        if (failed > 0) done + " " + resources.getQuantityString(R.plurals.files_failed, failed, failed) else done
    }
}

const val ROOT = "root"
const val PLACE_STARRED = "starred"
const val PLACE_SAFE = "safe"
const val PLACE_RECENT = "recent"
private val TILE_MIN = 150.dp
private val TILE_HEIGHT = 112.dp
private val DIVIDER_INSET = 72.dp
private const val RECENT_ON_HOME = 6
