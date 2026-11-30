package com.clementagil.somedayshelf.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.LibrarySort
import com.clementagil.somedayshelf.core.model.LibraryViewMode
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.ui.components.BookCover
import com.clementagil.somedayshelf.ui.components.durationText
import kotlin.math.roundToInt

@StringRes
fun ReadingStatus.shelfName(): Int = when (this) {
    ReadingStatus.UNREAD -> R.string.shelf_someday
    ReadingStatus.READING -> R.string.shelf_reading
    ReadingStatus.FINISHED -> R.string.shelf_finished
}

@Composable
fun LibraryDestination(
    onManageFolders: () -> Unit,
    /** Items without a reader yet (or missing files) show the actions sheet when tapped. */
    canOpen: (LibraryItem) -> Boolean,
    onOpen: (LibraryItem) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<LibraryItem?>(null) }

    LibraryScreen(
        state = state,
        onManageFolders = onManageFolders,
        onFilter = viewModel::setFilter,
        onToggleView = viewModel::toggleViewMode,
        onSort = viewModel::setSort,
        onQuery = viewModel::setQuery,
        // Missing files cannot be opened: their actions sheet explains why and offers removal.
        onOpen = { item -> if (item.isMissing || !canOpen(item)) selected = item else onOpen(item) },
        onLongPress = { selected = it },
    )

    selected?.let { item ->
        ItemActionsSheet(
            item = item,
            onDismiss = { selected = null },
            onSetStatus = { status ->
                viewModel.setStatus(item, status)
                selected = null
            },
            onRemove = {
                viewModel.removeMissing(item)
                selected = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(
    state: LibraryUiState,
    onManageFolders: () -> Unit,
    onFilter: (ReadingStatus?) -> Unit,
    onToggleView: () -> Unit,
    onSort: (LibrarySort) -> Unit,
    onQuery: (String) -> Unit,
    onOpen: (LibraryItem) -> Unit,
    onLongPress: (LibraryItem) -> Unit,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val showSearch = searchOpen || state.isSearching
    fun closeSearch() {
        onQuery("")
        searchOpen = false
    }
    BackHandler(enabled = showSearch) { closeSearch() }
    val streakDescription = pluralStringResource(R.plurals.library_streak, state.streakDays, state.streakDays)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (state.streakDays > 0) {
                        Text(
                            "🔥 ${state.streakDays}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .semantics { contentDescription = streakDescription },
                        )
                    }
                    if (!showSearch && !state.isLibraryEmpty) {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Outlined.Search, stringResource(R.string.library_search))
                        }
                    }
                    SortMenu(state.sort, onSort)
                    IconButton(onClick = onToggleView) {
                        if (state.viewMode == LibraryViewMode.GRID) {
                            Icon(Icons.AutoMirrored.Outlined.ViewList, stringResource(R.string.library_view_list))
                        } else {
                            Icon(Icons.Outlined.GridView, stringResource(R.string.library_view_grid))
                        }
                    }
                    IconButton(onClick = onManageFolders) {
                        Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.folders_title))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.isScanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                !state.isLoaded -> Unit
                state.isLibraryEmpty -> EmptyLibrary(onManageFolders)
                else -> {
                    if (showSearch) SearchField(state.query, onQuery, onClose = ::closeSearch)
                    FilterRow(state, onFilter)
                    ShelvesGrid(state, onOpen, onLongPress)
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Opening the search puts the cursor in the field (and brings up the keyboard).
    LaunchedEffect(Unit) { if (query.isEmpty()) focusRequester.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(stringResource(R.string.library_search_hint)) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.library_search_close)) }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .focusRequester(focusRequester),
    )
}

@Composable
private fun SortMenu(current: LibrarySort, onSort: (LibrarySort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.library_sort))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LibrarySort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                when (sort) {
                                    LibrarySort.LAST_OPENED -> R.string.library_sort_recent
                                    LibrarySort.TITLE -> R.string.library_sort_title
                                    LibrarySort.AUTHOR -> R.string.library_sort_author
                                },
                            ),
                        )
                    },
                    leadingIcon = { RadioButton(selected = sort == current, onClick = null) },
                    onClick = {
                        onSort(sort)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterRow(state: LibraryUiState, onFilter: (ReadingStatus?) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = state.filter == null,
            onClick = { onFilter(null) },
            label = { Text(stringResource(R.string.library_filter_all)) },
        )
        SHELF_ORDER.forEach { status ->
            FilterChip(
                selected = state.filter == status,
                onClick = { onFilter(status) },
                label = {
                    Text(stringResource(R.string.library_filter_count, stringResource(status.shelfName()), state.shelves[status].orEmpty().size))
                },
            )
        }
    }
}

@Composable
private fun ShelvesGrid(
    state: LibraryUiState,
    onOpen: (LibraryItem) -> Unit,
    onLongPress: (LibraryItem) -> Unit,
) {
    val isGrid = state.viewMode == LibraryViewMode.GRID
    val shelves = state.visibleShelves.map { it to state.shelves[it].orEmpty() }
    if (shelves.all { it.second.isEmpty() }) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                if (state.isSearching) stringResource(R.string.library_search_empty, state.query.trim())
                else stringResource(R.string.library_shelf_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = if (isGrid) GridCells.Adaptive(minSize = 108.dp) else GridCells.Fixed(1),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isGrid) 16.dp else 4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        val resume = state.continueItem
        if (state.filter == null && !state.isSearching && resume != null) {
            item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                ContinueCard(resume, onOpen = { onOpen(resume) })
            }
        }
        shelves.forEach { (status, items) ->
            if (items.isEmpty()) return@forEach
            // Section headers are only useful when several shelves are shown.
            if (state.filter == null) {
                item(key = "header-$status", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(status.shelfName()),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            items(items, key = { it.key }) { item ->
                val modifier = Modifier
                    .combinedClickable(onClick = { onOpen(item) }, onLongClick = { onLongPress(item) })
                    .alpha(if (item.isMissing) 0.45f else 1f)
                if (isGrid) GridCard(item, modifier) else ListRow(item, modifier)
            }
        }
    }
}

/** Hero card for the most recent book in progress. */
@Composable
private fun ContinueCard(item: LibraryItem, onOpen: () -> Unit) {
    val isAudio = item is LibraryItem.Audio
    val percent = (item.progress * 100).roundToInt()
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(item.title, item.coverPath, Modifier.width(56.dp).aspectRatio(2f / 3f))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(
                    stringResource(if (isAudio) R.string.library_continue_listening else R.string.library_continue_reading),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                LinearProgressIndicator(
                    progress = { item.progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp),
                    // The default track disappears on the secondary container colour.
                    trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.15f),
                    drawStopIndicator = {},
                )
                Text(
                    listOfNotNull(stringResource(R.string.library_percent, percent), timeLeftText(item)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FilledIconButton(onClick = onOpen) {
                Icon(
                    if (isAudio) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = stringResource(R.string.library_continue_action, item.title),
                )
            }
        }
    }
}

@Composable
private fun GridCard(item: LibraryItem, modifier: Modifier) {
    // The progress bar is visual only: expose it to TalkBack as text.
    val progressText = if (item.status == ReadingStatus.READING) {
        stringResource(R.string.library_percent, (item.progress * 100).roundToInt())
    } else {
        null
    }
    Column(modifier.semantics { progressText?.let { stateDescription = it } }) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            BookCover(item.title, item.coverPath, Modifier.fillMaxSize())
            if (item is LibraryItem.Audio) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp),
                ) {
                    Icon(
                        Icons.Outlined.Headphones,
                        contentDescription = stringResource(R.string.library_audiobook),
                        modifier = Modifier.padding(5.dp),
                    )
                }
            }
        }
        if (item.status == ReadingStatus.READING) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
                drawStopIndicator = {},
            )
        }
        Text(
            item.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            if (item.isMissing) stringResource(R.string.library_missing) else item.author.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = if (item.isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.status == ReadingStatus.READING && !item.isMissing) {
            timeLeftText(item)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
        }
    }
}

/** "~2 h 10 min left" (estimate) or "2 h 10 min left" (audiobook); null when unknown or done. */
@Composable
private fun timeLeftText(item: LibraryItem): String? {
    val ms = item.timeLeftMs?.takeIf { it > 0 } ?: return null
    return if (item.isTimeLeftExact) {
        stringResource(R.string.library_time_left, durationText(ms))
    } else {
        stringResource(R.string.library_time_left_estimate, durationText(roundEstimate(ms)))
    }
}

/** An estimate shouldn't look precise: 5-minute steps under an hour, 15-minute steps above. */
private fun roundEstimate(ms: Long): Long {
    val step = if (ms < 60 * 60_000L) 5 * 60_000L else 15 * 60_000L
    return ((ms + step / 2) / step * step).coerceAtLeast(step)
}

@Composable
private fun ListRow(item: LibraryItem, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(item.title, item.coverPath, Modifier.width(52.dp).aspectRatio(2f / 3f))
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.author?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val detail = when {
                item.isMissing -> stringResource(R.string.library_missing)
                item.status == ReadingStatus.READING ->
                    listOfNotNull(stringResource(R.string.library_percent, (item.progress * 100).roundToInt()), timeLeftText(item))
                        .joinToString(" · ")
                else -> null
            }
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.isMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (item is LibraryItem.Audio) {
            Icon(
                Icons.Outlined.Headphones,
                contentDescription = stringResource(R.string.library_audiobook),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyLibrary(onManageFolders: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.library_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onManageFolders, modifier = Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.folders_add))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemActionsSheet(
    item: LibraryItem,
    onDismiss: () -> Unit,
    onSetStatus: (ReadingStatus) -> Unit,
    onRemove: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (item.isMissing) {
                Text(
                    stringResource(R.string.library_missing_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            SHELF_ORDER.filter { it != item.status }.forEach { status ->
                ListItem(
                    leadingContent = {
                        Icon(
                            when (status) {
                                ReadingStatus.UNREAD -> Icons.Outlined.HourglassEmpty
                                ReadingStatus.READING -> Icons.Outlined.AutoStories
                                ReadingStatus.FINISHED -> Icons.Outlined.CheckCircle
                            },
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.clickable { onSetStatus(status) },
                ) { Text(stringResource(R.string.library_move_to, stringResource(status.shelfName()))) }
            }
            if (item.isMissing) {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onRemove),
                ) { Text(stringResource(R.string.library_remove)) }
            }
        }
    }
}
