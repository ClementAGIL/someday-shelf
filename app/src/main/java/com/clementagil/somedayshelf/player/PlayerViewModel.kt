package com.clementagil.somedayshelf.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookTrackEntity
import com.clementagil.somedayshelf.data.AudiobookRepository
import com.clementagil.somedayshelf.ui.navigation.PlayerRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerUiState(
    val audiobook: AudiobookEntity? = null,
    val tracks: List<AudiobookTrackEntity> = emptyList(),
    /** Playback of another book (or nothing) is shown as this book at its start until loading completes. */
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val isLoaded: Boolean = false,
) {
    /** This book is the one loaded in the player; otherwise only Play (which loads it) applies. */
    val isCurrent: Boolean get() = playback.audiobookId != null

    val isUnavailable: Boolean get() = isLoaded && (audiobook == null || audiobook.isMissing || tracks.isEmpty())

    /** Total time listened, across tracks. */
    val listenedMs: Long
        get() = tracks.take(playback.trackIndex).sumOf { it.durationMs } + playback.positionMs

    val totalMs: Long get() = audiobook?.totalDurationMs ?: 0
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: AudiobookRepository,
    private val connection: PlayerConnection,
    private val sleepTimer: SleepTimer,
) : ViewModel() {

    val sleepTimerState: StateFlow<SleepTimerState> = sleepTimer.state

    fun startSleepTimer(minutes: Int) = sleepTimer.startMinutes(minutes)

    fun sleepAtEndOfChapter() = sleepTimer.startEndOfChapter()

    fun cancelSleepTimer() = sleepTimer.cancel()

    private val audiobookId = savedState.toRoute<PlayerRoute>().audiobookId
    private val tracks = MutableStateFlow<List<AudiobookTrackEntity>?>(null)

    val uiState: StateFlow<PlayerUiState> = combine(
        repository.observe(audiobookId),
        tracks,
        connection.state,
    ) { audiobook, trackList, playback ->
        PlayerUiState(
            audiobook = audiobook,
            tracks = trackList.orEmpty(),
            playback = if (playback.audiobookId == audiobookId) playback else PlaybackSnapshot(),
            isLoaded = trackList != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerUiState())

    init {
        viewModelScope.launch {
            val loaded = repository.tracks(audiobookId)
            tracks.value = loaded
            val audiobook = repository.get(audiobookId)
            if (loaded.isNotEmpty() && audiobook != null && !audiobook.isMissing) connection.loadIfIdle(audiobookId)
        }
    }

    fun playPause() {
        // Opening the player of book A while book B plays: the first tap switches to A.
        if (connection.state.value.audiobookId != audiobookId) connection.load(audiobookId, playWhenReady = true)
        else connection.playPause()
    }

    // Transport controls act on the loaded book only: on this screen they must never move another
    // audiobook that happens to be loaded (that once played a different book to its end).
    private val isCurrent: Boolean get() = connection.state.value.audiobookId == audiobookId

    fun seekBack() { if (isCurrent) connection.seekBack() }

    fun seekForward() { if (isCurrent) connection.seekForward() }

    fun previousTrack() { if (isCurrent) connection.previousTrack() }

    fun nextTrack() { if (isCurrent) connection.nextTrack() }

    fun seekTo(positionMs: Long) { if (isCurrent) connection.seekTo(positionMs) }

    fun setSpeed(speed: Float) {
        if (isCurrent) connection.setSpeed(speed.coerceIn(AudiobookPlaylistBuilder.MIN_SPEED, AudiobookPlaylistBuilder.MAX_SPEED))
    }

    /** Picking a chapter of a book that isn't loaded makes it the saved position, then plays the book from there. */
    fun selectTrack(index: Int) {
        if (isCurrent) {
            connection.selectTrack(index)
            return
        }
        viewModelScope.launch {
            val speed = repository.progress(audiobookId)?.playbackSpeed ?: 1f
            repository.saveProgress(audiobookId, index, positionMs = 0, speed = speed)
            connection.load(audiobookId, playWhenReady = true)
        }
    }
}
