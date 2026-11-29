package com.clementagil.somedayshelf.reader.txt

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
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import com.clementagil.somedayshelf.sessions.SessionTarget
import com.clementagil.somedayshelf.ui.navigation.ReaderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import javax.inject.Inject
import kotlin.math.ceil

sealed interface TxtReaderState {
    data object Loading : TxtReaderState
    data class Ready(val title: String, val text: String, val initialOffset: Int) : TxtReaderState
    data class Failed(@param:StringRes val message: Int) : TxtReaderState
}

@HiltViewModel
class TxtReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val progressRepository: ReadingProgressRepository,
    private val settingsRepository: SettingsRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    private val sessionTracker = sessionTrackerFactory.create(SessionTarget.Ebook(bookId))

    private val _state = MutableStateFlow<TxtReaderState>(TxtReaderState.Loading)
    val state: StateFlow<TxtReaderState> = _state.asStateFlow()

    val readerSettings: StateFlow<ReaderSettings?> =
        settingsRepository.readerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private data class PageShown(val start: Int, val end: Int, val observedAt: Long)

    private val latest = MutableStateFlow<PageShown?>(null)
    @Volatile private var textLength = 0

    init {
        viewModelScope.launch { open() }
        @OptIn(FlowPreview::class)
        viewModelScope.launch { latest.filterNotNull().debounce(SAVE_DEBOUNCE_MS).collect(::save) }
    }

    private suspend fun open() {
        val book = progressRepository.getBook(bookId)
        if (book == null || book.isMissing) {
            _state.value = TxtReaderState.Failed(R.string.reader_error_missing)
            return
        }
        val text = withContext(io) { readText(book.fileUri) }
        if (text.isNullOrEmpty()) {
            _state.value = TxtReaderState.Failed(R.string.reader_error_open)
            return
        }
        textLength = text.length
        progressRepository.markOpened(bookId)
        val offset = book.progressLocator?.toIntOrNull()?.coerceIn(0, text.length - 1) ?: 0
        _state.value = TxtReaderState.Ready(book.title, text, offset)
    }

    /** UTF-8 when valid, otherwise Windows-1252 (common for old plain-text books). */
    private fun readText(uri: String): String? = try {
        // Bounded read: the file may have grown past the import limit since the last scan.
        val bytes = context.contentResolver.openInputStream(uri.toUri())?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (out.size() <= MAX_BYTES) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray().takeIf { it.size <= MAX_BYTES }
        } ?: return null
        val decoded = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
        HardWrapUnwrapper.unwrapIfHardWrapped(
            decoded.removePrefix(BYTE_ORDER_MARK).replace("\r\n", "\n").replace('\r', '\n'),
        )
    } catch (e: IOException) {
        Timber.w(e, "TXT read failed")
        null
    } catch (e: SecurityException) {
        Timber.w(e, "TXT access denied")
        null
    }

    fun updateReaderSettings(settings: ReaderSettings) {
        viewModelScope.launch { settingsRepository.updateReaderSettings(settings) }
    }

    /** A page [start, end) is on screen. */
    fun onPageShown(start: Int, end: Int) {
        latest.value = PageShown(start, end, SystemClock.elapsedRealtimeNanos())
        // Virtual pages of fixed length keep page stats independent of font size (like EPUB positions).
        sessionTracker.onPageChanged(start / VIRTUAL_PAGE_CHARS)
    }

    fun onReaderVisible() = sessionTracker.start()

    fun onReaderHidden() {
        sessionTracker.stop()
        latest.value?.let { appScope.launch { save(it) } }
    }

    private suspend fun save(page: PageShown) {
        val length = textLength
        if (length == 0) return
        progressRepository.saveProgress(
            bookId = bookId,
            observedAtNanos = page.observedAt,
            locator = page.start.toString(),
            percent = page.end.toFloat() / length,
            totalPages = ceil(length.toDouble() / VIRTUAL_PAGE_CHARS).toInt(),
        )
    }

    override fun onCleared() {
        latest.value?.let { appScope.launch { save(it) } }
        sessionTracker.release()
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 1_000L
        const val MAX_BYTES = 10 * 1024 * 1024
        const val VIRTUAL_PAGE_CHARS = 1_500
        val BYTE_ORDER_MARK = Char(0xFEFF).toString()
    }
}
