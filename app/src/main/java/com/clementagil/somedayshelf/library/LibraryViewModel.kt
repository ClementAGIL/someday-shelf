package com.clementagil.somedayshelf.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    val viewMode: LibraryViewMode = LibraryViewMode.GRID,
    val sort: LibrarySort = LibrarySort.LAST_OPENED,
    val isScanning: Boolean = false,
    val streakDays: Int = 0,
    /** The in-progress book or audiobook touched most recently: one tap to resume it. */
    val continueItem: LibraryItem? = null,
    val isLoaded: Boolean = false,
) {
    val isLibraryEmpty: Boolean get() = isLoaded && shelves.values.all { it.isEmpty() }
    val visibleShelves: List<ReadingStatus> get() = if (filter == null) SHELF_ORDER else listOf(filter)
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val settings: SettingsRepository,
    gamification: GamificationRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val filter = savedState.getStateFlow<String?>(KEY_FILTER, null)

    private val items = combine(repository.books, repository.audiobooks, repository.audiobookListened) { books, audiobooks, listened ->
        val listenedById = listened.associate { it.audiobookId to it.listenedMs }
        books.map { LibraryItem.Ebook(it) } + audiobooks.map { LibraryItem.Audio(it, listenedById[it.id] ?: 0L) }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        items,
        settings.settings,
        filter,
        repository.isScanning,
        gamification.progress,
    ) { all, prefs, filterName, scanning, progress ->
        val sorted = all.sortedFor(prefs.librarySort)
        LibraryUiState(
            shelves = SHELF_ORDER.associateWith { status -> sorted.filter { it.status == status } },
            filter = ReadingStatus.entries.firstOrNull { it.name == filterName },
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
    }
}
