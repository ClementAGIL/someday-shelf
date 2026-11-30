package com.clementagil.somedayshelf.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.model.LibrarySort
import com.clementagil.somedayshelf.core.model.LibraryViewMode
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.data.LibraryRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.gamification.GamificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Shelves in display order: what you are reading first, then the pile, then the trophies. */
val SHELF_ORDER = listOf(ReadingStatus.READING, ReadingStatus.UNREAD, ReadingStatus.FINISHED)

data class LibraryUiState(
    val shelves: Map<ReadingStatus, List<LibraryItem>> = emptyMap(),
    /** Null shows every shelf. */
    val filter: ReadingStatus? = null,
    /** Title/author search; shelves only hold matching items while it is not blank. */
    val query: String = "",
    /** Items in the library regardless of the search. */
    val totalItems: Int = 0,
    val viewMode: LibraryViewMode = LibraryViewMode.GRID,
    val sort: LibrarySort = LibrarySort.LAST_OPENED,
    val isScanning: Boolean = false,
    val streakDays: Int = 0,
    /** The in-progress book or audiobook touched most recently: one tap to resume it. */
    val continueItem: LibraryItem? = null,
    val isLoaded: Boolean = false,
) {
    val isLibraryEmpty: Boolean get() = isLoaded && totalItems == 0
    val isSearching: Boolean get() = query.isNotBlank()
    val visibleShelves: List<ReadingStatus> get() = if (filter == null) SHELF_ORDER else listOf(filter)
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val settings: SettingsRepository,
    gamification: GamificationRepository,
    sessionDao: ReadingSessionDao,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val filter = savedState.getStateFlow<String?>(KEY_FILTER, null)
    private val query = savedState.getStateFlow(KEY_QUERY, "")

    private val items = combine(
        repository.books,
        repository.audiobooks,
        repository.audiobookListened,
        sessionDao.observeBookPaces(),
    ) { books, audiobooks, listened, paces ->
        val listenedById = listened.associate { it.audiobookId to it.listenedMs }
        val estimator = TimeLeftEstimator(paces)
        books.map { LibraryItem.Ebook(it, estimator.remainingMs(it)) } + audiobooks.map { LibraryItem.Audio(it, listenedById[it.id] ?: 0L) }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        items,
        settings.settings,
        combine(filter, query, ::Pair),
        repository.isScanning,
        gamification.progress,
    ) { all, prefs, (filterName, search), scanning, progress ->
        val searchKey = search.trim().searchKey()
        val sorted = all.filter { it.matches(searchKey) }.sortedFor(prefs.librarySort)
        LibraryUiState(
            shelves = SHELF_ORDER.associateWith { status -> sorted.filter { it.status == status } },
            filter = ReadingStatus.entries.firstOrNull { it.name == filterName },
            query = search,
            totalItems = all.size,
            viewMode = prefs.libraryViewMode,
            sort = prefs.librarySort,
            isScanning = scanning,
            streakDays = progress.currentStreakDays,
            continueItem = all
                .filter { it.status == ReadingStatus.READING && !it.isMissing && it.lastActivityAt != null }
                .maxByOrNull { it.lastActivityAt ?: Long.MIN_VALUE },
            isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setFilter(status: ReadingStatus?) {
        savedState[KEY_FILTER] = status?.name
    }

    fun setQuery(text: String) {
        savedState[KEY_QUERY] = text.take(MAX_QUERY_LENGTH)
    }

    fun toggleViewMode() {
        val next = if (uiState.value.viewMode == LibraryViewMode.GRID) LibraryViewMode.LIST else LibraryViewMode.GRID
        viewModelScope.launch { settings.setLibraryViewMode(next) }
    }

    fun setSort(sort: LibrarySort) {
        viewModelScope.launch { settings.setLibrarySort(sort) }
    }

    fun setStatus(item: LibraryItem, status: ReadingStatus) {
        viewModelScope.launch {
            when (item) {
                is LibraryItem.Ebook -> repository.setBookStatus(item.id, status)
                is LibraryItem.Audio -> repository.setAudiobookStatus(item.id, status)
            }
        }
    }

    fun removeMissing(item: LibraryItem) {
        viewModelScope.launch {
            when (item) {
                is LibraryItem.Ebook -> repository.removeMissingBook(item.id)
                is LibraryItem.Audio -> repository.removeMissingAudiobook(item.id)
            }
        }
    }

    private companion object {
        const val KEY_FILTER = "filter"
        const val KEY_QUERY = "query"
        const val MAX_QUERY_LENGTH = 100
    }
}
