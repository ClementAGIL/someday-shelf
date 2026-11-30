package com.clementagil.somedayshelf.reader.paged

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import com.clementagil.somedayshelf.sessions.SessionTarget
import com.clementagil.somedayshelf.ui.navigation.ReaderRoute
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PagedReaderState {
    data object Loading : PagedReaderState
    data class Ready(val title: String, val source: PageSource, val initialPage: Int) : PagedReaderState
    data class Failed(@param:StringRes val message: Int) : PagedReaderState
}

/**
 * Shared logic of fixed-layout readers (PDF, comics): open the [PageSource], resume at the stored page
 * index, save the page debounced + on stop, and track reading sessions per page turn.
 */
abstract class PagedReaderViewModel(
    savedState: SavedStateHandle,
    private val progressRepository: ReadingProgressRepository,
    private val settingsRepository: SettingsRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    private val sessionTracker = sessionTrackerFactory.create(SessionTarget.Ebook(bookId))

    private val _state = MutableStateFlow<PagedReaderState>(PagedReaderState.Loading)
    val state: StateFlow<PagedReaderState> = _state.asStateFlow()

    val readerSettings: StateFlow<ReaderSettings?> =
        settingsRepository.readerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun updateReaderSettings(settings: ReaderSettings) {
        viewModelScope.launch { settingsRepository.updateReaderSettings(settings) }
    }

    /** Current page index with the monotonic time it was observed (orders concurrent saves). */
    private val latest = MutableStateFlow<Pair<Int, Long>?>(null)
    private var source: PageSource? = null

    /** Kept after the source is closed so the final save in onCleared still has it. */
    @Volatile private var pageCount = 0

    /** Opens the document. Throws [PageSourceException] with a user-facing reason on failure. */
    protected abstract suspend fun openSource(book: BookEntity): PageSource

    init {
        viewModelScope.launch { open() }
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            latest.filterNotNull().debounce(SAVE_DEBOUNCE_MS).collect { (page, at) -> save(page, at) }
        }
    }

    private suspend fun open() {
        val book = progressRepository.getBook(bookId)
        if (book == null || book.isMissing) {
            _state.value = PagedReaderState.Failed(R.string.reader_error_missing)
            return
        }
        val opened = try {
            openSource(book)
        } catch (e: PageSourceException) {
            _state.value = PagedReaderState.Failed(e.userMessage)
            return
        }
        if (opened.pageCount == 0) {
            opened.close()
            _state.value = PagedReaderState.Failed(R.string.reader_error_open)
            return
        }
        source = opened
        pageCount = opened.pageCount
        progressRepository.markOpened(bookId)
        // Locators of fixed-layout books are page indexes; anything else restarts at the first page.
        val initialPage = book.progressLocator?.toIntOrNull()?.coerceIn(0, opened.pageCount - 1) ?: 0
        _state.value = PagedReaderState.Ready(book.title, opened, initialPage)
    }

    fun onPageChanged(page: Int) {
        latest.value = page to SystemClock.elapsedRealtimeNanos()
        sessionTracker.onPageChanged(page)
    }

    fun onReaderVisible() = sessionTracker.start()

    fun onReaderHidden() {
        sessionTracker.stop()
        flush()
    }

    private fun flush() {
        val (page, at) = latest.value ?: return
        appScope.launch { save(page, at) }
    }

    private suspend fun save(page: Int, observedAt: Long) {
        if (pageCount == 0) return
        progressRepository.saveProgress(
            bookId = bookId,
            observedAtNanos = observedAt,
            locator = page.toString(),
            // Reaching the last page counts as having read it.
            percent = (page + 1f) / pageCount,
            totalPages = pageCount,
        )
    }

    override fun onCleared() {
        flush()
        sessionTracker.release()
        source?.let { s -> appScope.launch { s.close() } }
        source = null
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 1_000L
    }
}
