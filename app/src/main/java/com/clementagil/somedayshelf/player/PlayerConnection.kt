package com.clementagil.somedayshelf.player

import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton

/** What the UI shows about playback. Positions are relative to the current track (clip). */
data class PlaybackSnapshot(
    val audiobookId: Long? = null,
    val trackIndex: Int = 0,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** The last track played to its end. */
    val isEnded: Boolean = false,
    val speed: Float = 1f,
)

/**
 * Single app-wide [MediaController] to [PlaybackService], connected while the app is in the
 * foreground (released in background so the service can stop once playback is over).
 * All controller calls happen on the main thread, as Media3 requires.
 */
@Singleton
class PlayerConnection @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var connecting: Job? = null
    private var poller: Job? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()

    init {
        scope.launch { ProcessLifecycleOwner.get().lifecycle.addObserver(this@PlayerConnection) }
    }

    override fun onStart(owner: LifecycleOwner) = connect()

    override fun onStop(owner: LifecycleOwner) {
        connecting?.cancel()
        connecting = null
        poller?.cancel()
        controller?.release()
        controller = null
    }

    /** Runs [action] now if connected, otherwise once the controller is ready. */
    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: run {
            pendingActions += action
            connect()
        }
    }

    private fun connect() {
        if (controller != null || connecting?.isActive == true) return
        connecting = scope.launch {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val connected = try {
                MediaController.Builder(context, token).buildAsync().await()
            } catch (e: ExecutionException) {
                Timber.w(e, "Player connection failed")
                return@launch
            }
            controller = connected
            connected.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = publish(player)
            })
            publish(connected)
            pendingActions.toList().also { pendingActions.clear() }.forEach { it(connected) }
        }
    }

    private fun publish(player: Player) {
        _state.value = PlaybackSnapshot(
            audiobookId = player.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf),
            trackIndex = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            isEnded = player.playbackState == Player.STATE_ENDED,
            speed = player.playbackParameters.speed,
        )
        // Positions are not pushed by Media3: poll while playing.
        if (player.isPlaying && poller?.isActive != true) {
            poller = scope.launch {
                while (isActive && player.isPlaying) {
                    delay(POSITION_POLL_MS)
                    publish(player)
                }
            }
        }
    }

    /** Loads [audiobookId] (resuming at its saved position) unless it is already the current book. */
    fun load(audiobookId: Long, playWhenReady: Boolean = false) = withController { c ->
        val current = c.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf)
        if (current != audiobookId) {
            // An ended book keeps playWhenReady: without this, the next book would start on its own.
            if (!playWhenReady) c.pause()
            c.setMediaItem(MediaItem.Builder().setMediaId(MediaIds.audiobook(audiobookId)).build())
            c.prepare()
        }
        if (playWhenReady) c.play()
    }

    /**
     * Prepares [audiobookId] only if nothing is loaded or the loaded book has ended: opening a book
     * never interrupts another one that is still in progress.
     */
    fun loadIfIdle(audiobookId: Long) = withController { c ->
        if (c.currentMediaItem == null || c.playbackState == Player.STATE_ENDED) load(audiobookId)
    }

    fun playPause() = withController { c ->
        when {
            c.isPlaying -> c.pause()
            // A finished book starts over from its first chapter.
            c.playbackState == Player.STATE_ENDED -> {
                c.seekTo(0, 0)
                c.play()
            }
            else -> c.play()
        }
    }

    fun seekBack() = withController { it.seekBack() }

    fun seekForward() = withController { it.seekForward() }

    fun previousTrack() = withController { c ->
        // Like most players: restart the chapter unless we are at its very beginning.
        if (c.currentPosition > RESTART_THRESHOLD_MS || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem()
    }

    fun nextTrack() = withController { c -> if (c.hasNextMediaItem()) c.seekToNextMediaItem() }

    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    fun selectTrack(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.seekTo(index, 0)
    }

    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    private companion object {
        const val POSITION_POLL_MS = 500L
        const val RESTART_THRESHOLD_MS = 3_000L
    }
}
