package com.clementagil.somedayshelf.player

import android.app.PendingIntent
import android.content.Intent
import android.database.sqlite.SQLiteException
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.clementagil.somedayshelf.MainActivity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.data.AudiobookRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTracker
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import com.clementagil.somedayshelf.sessions.SessionTarget
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Background audiobook playback: ExoPlayer + MediaSession (notification, lockscreen, Bluetooth).
 * Controllers only ever send `audiobook:<id>` media IDs; the playlist (files, M4B chapter clips,
 * start position, speed) is resolved here from the database.
 */
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var repository: AudiobookRepository
    @Inject lateinit var playlistBuilder: AudiobookPlaylistBuilder
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    @Inject lateinit var sessionTrackerFactory: ReadingSessionTrackerFactory
    @Inject lateinit var sleepTimer: SleepTimer
    @Inject lateinit var settingsRepository: SettingsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var progressTicker: Job? = null

    /** Listening-session tracker of the audiobook currently loaded (one per book). */
    private var tracker: ReadingSessionTracker? = null
    private var trackedAudiobookId: Long? = null

    /** Mirrors the smart-rewind setting (read on the main thread when play is pressed). */
    private var smartRewindEnabled = false

    /** Wall-clock time of the last user pause (not a buffering stall); null while playing. */
    private var pausedAtMs: Long? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(SKIP_MS)
            .setSeekForwardIncrementMs(SKIP_MS)
            .build()
        player.addListener(PlayerListener(player))
        enforceSleepTimer(player)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        serviceScope.launch {
            settingsRepository.settings.map { it.smartRewind }.collectLatest { smartRewindEnabled = it }
        }

        session = MediaSession.Builder(this, SmartRewindPlayer(player))
            .setCallback(SessionCallback())
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        tracker?.release()
        tracker = null
        session?.let { s ->
            saveProgress(s.player)
            s.player.release()
            s.release()
        }
        session = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /** Persists the current position on the application scope so it completes after the service dies. */
    private fun saveProgress(player: Player) {
        val audiobookId = player.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf) ?: return
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val speed = player.playbackParameters.speed
        appScope.launch {
            try {
                repository.saveProgress(audiobookId, index, position, speed)
            } catch (e: SQLiteException) {
                // The audiobook was removed from the library while playing.
                Timber.w(e, "Could not save audiobook progress")
            }
        }
    }

    /**
     * Timed mode pauses when the deadline passes; end-of-chapter mode uses ExoPlayer's
     * pause-at-end-of-item and is cleared once that pause happens.
     */
    @OptIn(UnstableApi::class) // pauseAtEndOfMediaItems is stable in practice but still annotated unstable.
    private fun enforceSleepTimer(player: ExoPlayer) {
        serviceScope.launch {
            sleepTimer.state.collectLatest { state ->
                player.pauseAtEndOfMediaItems = state is SleepTimerState.EndOfChapter
                if (state is SleepTimerState.Timed) {
                    delay(state.remainingMs())
                    player.pause()
                    sleepTimer.cancel()
                }
            }
        }
    }

    /**
     * Every play command (app, notification, headset, Bluetooth) goes through the session, hence
     * through this wrapper: it replays a few seconds after a long enough pause. Seeking stays inside the
     * current item, so an M4B chapter clip never rewinds into the previous chapter.
     * ForwardingPlayer is the documented way to intercept session commands but is annotated unstable.
     */
    @OptIn(UnstableApi::class)
    private inner class SmartRewindPlayer(player: Player) : ForwardingPlayer(player) {
        override fun play() {
            rewindIfPaused()
            super.play()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) rewindIfPaused()
            super.setPlayWhenReady(playWhenReady)
        }

        private fun rewindIfPaused() {
            val pausedAt = pausedAtMs ?: return
            pausedAtMs = null
            if (!smartRewindEnabled || isPlaying || currentMediaItem == null) return
            val rewind = SmartRewind.rewindMs(System.currentTimeMillis() - pausedAt)
            if (rewind > 0) seekTo((currentPosition - rewind).coerceAtLeast(0))
        }
    }

    private fun trackerFor(audiobookId: Long): ReadingSessionTracker {
        if (trackedAudiobookId != audiobookId) {
            tracker?.release()
            tracker = sessionTrackerFactory.create(SessionTarget.Audiobook(audiobookId))
            trackedAudiobookId = audiobookId
        }
        return requireNotNull(tracker)
    }

    private inner class PlayerListener(private val player: Player) : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressTicker?.cancel()
            val audiobookId = player.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf)
            if (isPlaying) {
                audiobookId?.let { id ->
                    serviceScope.launch { repository.markPlayed(id) }
                    trackerFor(id).start()
                }
                progressTicker = serviceScope.launch {
                    while (isActive) {
                        delay(SAVE_INTERVAL_MS)
                        saveProgress(player)
                    }
                }
            } else {
                tracker?.stop()
                saveProgress(player)
                // A buffering stall or a transient focus loss keeps playWhenReady: that's not a pause.
                if (!player.playWhenReady) pausedAtMs = System.currentTimeMillis()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepTimer.cancel()
        }

        /** The last track ended: the audiobook is finished (only moves books from Reading now). */
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_ENDED || player.hasNextMediaItem()) return
            val id = player.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf) ?: return
            serviceScope.launch { repository.finishIfReading(id) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveProgress(player)

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = saveProgress(player)
    }

    // MediaItemsWithStartPosition is marked unstable in Media3 1.x but is the documented way to resume.
    @OptIn(UnstableApi::class)
    private inner class SessionCallback : MediaSession.Callback {
        /**
         * Only our own `audiobook:<id>` IDs are accepted: items carrying a URI from another app's
         * controller would otherwise be played with this app's storage permissions.
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> = serviceScope.future {
            val id = mediaItems.singleOrNull()?.mediaId?.let(MediaIds::audiobookIdOf)
                ?: throw UnsupportedOperationException("Only audiobook IDs can be played")
            resolve(mediaSession, id)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future {
            throw UnsupportedOperationException("Adding items to an audiobook playlist is not supported")
        }

        /** System "resume playback" (e.g. from the media controls after a reboot): last audiobook played. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> = serviceScope.future {
            val recent = repository.mostRecentProgress() ?: throw UnsupportedOperationException("Nothing to resume")
            resolve(mediaSession, recent.audiobookId)
        }

        private suspend fun resolve(mediaSession: MediaSession, audiobookId: Long): MediaItemsWithStartPosition {
            val playlist = playlistBuilder.build(audiobookId)
                ?: throw UnsupportedOperationException("Audiobook unavailable")
            mediaSession.player.setPlaybackSpeed(playlist.speed)
            // A freshly loaded book resumes from a pause that started when its position was last saved.
            pausedAtMs = repository.progress(audiobookId)?.updatedAt
            return MediaItemsWithStartPosition(playlist.items, playlist.startIndex, playlist.startPositionMs)
        }
    }

    companion object {
        const val SKIP_MS = 30_000L
        private const val SAVE_INTERVAL_MS = 5_000L
    }
}
