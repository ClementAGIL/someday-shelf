package com.clementagil.somedayshelf.reader.pdf

import android.content.Context
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.di.IoDispatcher
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import com.clementagil.somedayshelf.sessions.SessionTarget
import com.clementagil.somedayshelf.ui.navigation.ReaderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

sealed interface PdfReaderState {
    data object Loading : PdfReaderState
    data class Ready(val title: String, val renderer: PdfPageRenderer, val initialPage: Int) : PdfReaderState
    data class Failed(@param:StringRes val message: Int) : PdfReaderState
}

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val progressRepository: ReadingProgressRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    private val sessionTracker = sessionTrackerFactory.create(SessionTarget.Ebook(bookId))

    private val _state = MutableStateFlow<PdfReaderState>(PdfReaderState.Loading)
    val state: StateFlow<PdfReaderState> = _state.asStateFlow()

    /** Current page index with the monotonic time it was observed (orders concurrent saves). */
    private val latest = MutableStateFlow<Pair<Int, Long>?>(null)
    private var renderer: PdfPageRenderer? = null
    /** Kept after the renderer is closed so the final save in onCleared still has it. */
    @Volatile private var pageCount = 0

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
            _state.value = PdfReaderState.Failed(R.string.reader_error_missing)
            return
        }
        val opened = withContext(io) {
            try {
                context.contentResolver.openFileDescriptor(book.fileUri.toUri(), "r")
                    ?.let { PdfPageRenderer(it, io.limitedParallelism(1)) }
            } catch (e: IOException) {
                Timber.w(e, "PDF open failed")
                null
            } catch (e: SecurityException) {
                Timber.w(e, "PDF is protected or access was revoked")
                _state.value = PdfReaderState.Failed(R.string.reader_error_protected)
                return@withContext null
            }
        }
        if (opened == null) {
            if (_state.value is PdfReaderState.Loading) _state.value = PdfReaderState.Failed(R.string.reader_error_open)
            return
        }
        if (opened.pageCount == 0) {
            opened.close()
            _state.value = PdfReaderState.Failed(R.string.reader_error_open)
            return
        }
        renderer = opened
        pageCount = opened.pageCount
        progressRepository.markOpened(bookId)
        val initialPage = book.progressLocator?.toIntOrNull()?.coerceIn(0, opened.pageCount - 1) ?: 0
        _state.value = PdfReaderState.Ready(book.title, opened, initialPage)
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
        renderer?.let { r -> appScope.launch { r.close() } }
        renderer = null
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 1_000L
    }
}
