package com.clementagil.somedayshelf.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.data.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val audiobooks: List<AudiobookEntity> = emptyList(),
    val isScanning: Boolean = false,
    val isLoaded: Boolean = false,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    repository: LibraryRepository,
) : ViewModel() {
    val uiState: StateFlow<LibraryUiState> = combine(
        repository.books,
        repository.audiobooks,
        repository.isScanning,
    ) { books, audiobooks, scanning ->
        LibraryUiState(
            books = books.sortedBy { it.title.lowercase() },
            audiobooks = audiobooks.sortedBy { it.title.lowercase() },
            isScanning = scanning,
            isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())
}
