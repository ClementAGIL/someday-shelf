package com.clementagil.somedayshelf.player

import android.app.PendingIntent
import android.content.Intent
import android.database.sqlite.SQLiteException
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var progressTicker: Job? = null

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

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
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

    private inner class PlayerListener(private val player: Player) : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressTicker?.cancel()
            if (isPlaying) {
                player.currentMediaItem?.mediaId?.let(MediaIds::audiobookIdOf)?.let { id ->
                    serviceScope.launch { repository.markPlayed(id) }
                }
                progressTicker = serviceScope.launch {
                    while (isActive) {
                        delay(SAVE_INTERVAL_MS)
                        saveProgress(player)
                    }
                }
            } else {
                saveProgress(player)
            }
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
            return MediaItemsWithStartPosition(playlist.items, playlist.startIndex, playlist.startPositionMs)
        }
    }

    companion object {
        const val SKIP_MS = 30_000L
        private const val SAVE_INTERVAL_MS = 5_000L
    }
}
