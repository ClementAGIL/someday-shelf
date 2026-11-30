package com.clementagil.somedayshelf.player

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.data.AudiobookRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Media IDs exchanged between the UI and [PlaybackService]: `audiobook:<id>` (+ `:<track>` for items). */
object MediaIds {
    private const val PREFIX = "audiobook:"

    fun audiobook(id: Long) = "$PREFIX$id"

    fun track(id: Long, trackIndex: Int) = "$PREFIX$id:$trackIndex"

    fun audiobookIdOf(mediaId: String): Long? =
        mediaId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.substringBefore(':')?.toLongOrNull()
}

class AudiobookPlaylist(
    val items: List<MediaItem>,
    val startIndex: Int,
    val startPositionMs: Long,
    val speed: Float,
)

/** Builds the ExoPlayer playlist of an audiobook, resuming at its saved position. */
class AudiobookPlaylistBuilder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: AudiobookRepository,
) {
    suspend fun build(audiobookId: Long): AudiobookPlaylist? {
        val audiobook = repository.get(audiobookId)?.takeUnless { it.isMissing } ?: return null
        val tracks = repository.tracks(audiobookId).ifEmpty { return null }
        val progress = repository.progress(audiobookId)
        val artwork: Uri? = audiobook.coverPath?.let { File(it).takeIf(File::exists)?.toUri() }

        val items = tracks.mapIndexed { index, track ->
            MediaItem.Builder()
                .setMediaId(MediaIds.track(audiobookId, index))
                .setUri(track.fileUri.toUri())
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.startOffsetMs)
                        .setEndPositionMs(track.endOffsetMs ?: C.TIME_END_OF_SOURCE)
                        .build(),
                )
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.chapterTitle ?: context.getString(R.string.player_chapter_number, index + 1))
                        .setArtist(audiobook.author)
                        .setAlbumTitle(audiobook.title)
                        .setArtworkUri(artwork)
                        .setTrackNumber(index + 1)
                        .setTotalTrackCount(tracks.size)
                        .build(),
                )
                .build()
        }

        // A rescan may have shrunk the track list: clamp, and restart the track if the index moved.
        val savedIndex = progress?.currentTrackIndex ?: 0
        var startIndex = savedIndex.coerceIn(0, tracks.lastIndex)
        val trackDuration = tracks[startIndex].durationMs
        var startPosition = if (startIndex != savedIndex) {
            0L
        } else {
            (progress?.positionMs ?: 0L).coerceIn(0L, (trackDuration - 1).coerceAtLeast(0L))
        }
        // Saved at the very end (a finished book): start over. Resuming there would end playback at
        // once, and the book would be marked finished again without being listened to.
        if (startIndex == tracks.lastIndex && trackDuration > END_TOLERANCE_MS && startPosition >= trackDuration - END_TOLERANCE_MS) {
            startIndex = 0
            startPosition = 0L
        }
        return AudiobookPlaylist(
            items = items,
            startIndex = startIndex,
            startPositionMs = startPosition,
            speed = (progress?.playbackSpeed ?: 1f).coerceIn(MIN_SPEED, MAX_SPEED),
        )
    }

    companion object {
        const val MIN_SPEED = 0.75f
        const val MAX_SPEED = 3f
        private const val END_TOLERANCE_MS = 3_000L
    }
}
