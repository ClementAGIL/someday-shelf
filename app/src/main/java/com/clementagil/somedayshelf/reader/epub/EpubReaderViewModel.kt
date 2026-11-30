package com.clementagil.somedayshelf.reader.epub

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import com.clementagil.somedayshelf.sessions.SessionTarget
import com.clementagil.somedayshelf.ui.navigation.ReaderRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface EpubReaderState {
    data object Loading : EpubReaderState
    data class Ready(
        val title: String,
        val publication: Publication,
        val initialLocator: Locator?,
        val tableOfContents: List<TocEntry>,
    ) : EpubReaderState
    data class Failed(@param:StringRes val message: Int) : EpubReaderState
}

/** One line of the table of contents; [depth] 0 for top-level chapters. */
data class TocEntry(val title: String, val depth: Int, val link: Link)

/** Requests for the navigator, which lives in the composition. */
sealed interface JumpRequest {
    data class ToLocator(val locator: Locator) : JumpRequest
    data class ToLink(val link: Link) : JumpRequest
}

/** Flattens Readium's nested table of contents, keeping titled entries only. */
private fun flattenToc(links: List<Link>, depth: Int = 0): List<TocEntry> = links.flatMap { link ->
    val self = link.title?.trim()?.takeIf { it.isNotEmpty() }?.let { listOf(TocEntry(it, depth, link)) }.orEmpty()
    self + flattenToc(link.children, depth + 1)
}

/** Position shown in the reader chrome; [page]/[pageCount] are Readium positions (font-size independent). */
data class ReadingPosition(val chapter: String?, val page: Int?, val pageCount: Int?, val progress: Float)

@HiltViewModel
class EpubReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val progressRepository: ReadingProgressRepository,
    private val settingsRepository: SettingsRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val bookId = savedState.toRoute<ReaderRoute>().bookId
    private val sessionTracker = sessionTrackerFactory.create(SessionTarget.Ebook(bookId))

    private val _state = MutableStateFlow<EpubReaderState>(EpubReaderState.Loading)
    val state: StateFlow<EpubReaderState> = _state.asStateFlow()

    /** Null until loaded, so the navigator is created with the right typography (no restyle flash). */
    val readerSettings: StateFlow<ReaderSettings?> =
        settingsRepository.readerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun updateReaderSettings(settings: ReaderSettings) {
        viewModelScope.launch { settingsRepository.updateReaderSettings(settings) }
    }

    private val _position = MutableStateFlow<ReadingPosition?>(null)
    val position: StateFlow<ReadingPosition?> = _position.asStateFlow()

    /** Latest locator with the monotonic time it was observed (orders concurrent saves). */
    private val latest = MutableStateFlow<Pair<Locator, Long>?>(null)
    /** Readium positions (font-independent pages): seek targets and page count. */
    @Volatile private var positions: List<Locator> = emptyList()
    private val totalPositions: Int? get() = positions.size.takeIf { it > 0 }

    private val _jumps = Channel<JumpRequest>(Channel.BUFFERED)
    val jumps = _jumps.receiveAsFlow()
    private var publication: Publication? = null

    init {
        viewModelScope.launch { open() }
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            latest.filterNotNull().debounce(SAVE_DEBOUNCE_MS).collect { (locator, at) -> save(locator, at) }
        }
    }

    private suspend fun open() {
        val book = progressRepository.getBook(bookId)
        if (book == null || book.isMissing) {
            _state.value = EpubReaderState.Failed(R.string.reader_error_missing)
            return
        }
        val url = book.fileUri.toUri().toAbsoluteUrl()
        val asset = url?.let { assetRetriever.retrieve(it).getOrElse { null } }
        if (asset == null) {
            _state.value = EpubReaderState.Failed(R.string.reader_error_open)
            return
        }
        val opened = publicationOpener.open(asset, allowUserInteraction = false).getOrElse {
            Timber.w("EPUB open failed: %s", it.message)
            asset.close()
            _state.value = EpubReaderState.Failed(R.string.reader_error_open)
            return
        }
        publication = opened
        progressRepository.markOpened(bookId)
        _state.value = EpubReaderState.Ready(
            title = book.title,
            publication = opened,
            initialLocator = book.progressLocator?.let(::parseLocator),
            tableOfContents = flattenToc(opened.tableOfContents),
        )
        // Total positions ("pages" independent of font size) are computed once, off the critical path.
        positions = opened.positions()
        _position.value = _position.value?.copy(pageCount = totalPositions)
    }

    /** Called with every locator the navigator emits (page turns, jumps, layout changes). */
    fun onLocatorChanged(locator: Locator) {
        latest.value = locator to SystemClock.elapsedRealtimeNanos()
        sessionTracker.onPageChanged(locator.locations.position)
        _position.value = ReadingPosition(
            chapter = locator.title,
            page = locator.locations.position,
            pageCount = totalPositions,
            progress = (locator.locations.totalProgression ?: 0.0).toFloat(),
        )
    }

    /** Jumps to [fraction] (0..1) of the book, on a Readium position. */
    fun seekTo(fraction: Float) {
        val all = positions
        if (all.isEmpty()) return
        _jumps.trySend(JumpRequest.ToLocator(all[(fraction.coerceIn(0f, 1f) * all.lastIndex).roundToInt()]))
    }

    fun goTo(entry: TocEntry) {
        _jumps.trySend(JumpRequest.ToLink(entry.link))
    }

    /** The locator to restore after a configuration change, falling back to the stored one. */
    fun currentLocator(): Locator? = latest.value?.first ?: (state.value as? EpubReaderState.Ready)?.initialLocator

    /** The book is on screen: reading time may be counted. */
    fun onReaderVisible() = sessionTracker.start()

    /** The reader left the foreground: close the session and persist the position right away. */
    fun onReaderHidden() {
        sessionTracker.stop()
        flush()
    }

    /** Saves immediately. Runs on the application scope so it survives the screen being closed. */
    private fun flush() {
        val (locator, at) = latest.value ?: return
        appScope.launch { save(locator, at) }
    }

    private suspend fun save(locator: Locator, observedAt: Long) {
        progressRepository.saveProgress(
            bookId = bookId,
            observedAtNanos = observedAt,
            locator = locator.toJSON().toString(),
            percent = (locator.locations.totalProgression ?: 0.0).toFloat(),
            totalPages = totalPositions,
        )
    }

    override fun onCleared() {
        flush()
        sessionTracker.release()
        // The navigator fragment is already gone when the ViewModel is cleared.
        publication?.let { pub -> appScope.launch { pub.close() } }
        publication = null
    }

    private fun parseLocator(json: String): Locator? = try {
        Locator.fromJSON(JSONObject(json))
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 1_000L
    }
}
