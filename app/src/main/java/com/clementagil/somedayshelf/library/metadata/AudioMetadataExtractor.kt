package com.clementagil.somedayshelf.library.metadata

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileInputStream
import java.io.IOException
import javax.inject.Inject
import timber.log.Timber

class AudioFileMetadata(
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val durationMs: Long = 0,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val picture: ByteArray? = null,
)

class AudioMetadataExtractor @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun extract(uri: Uri, withPicture: Boolean): AudioFileMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()
                ?.takeIf { it.isNotEmpty() && it.lowercase() !in PLACEHOLDER_TAGS }
            AudioFileMetadata(
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: tag(MediaMetadataRetriever.METADATA_KEY_AUTHOR),
                durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
                trackNumber = parseIndex(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                discNumber = parseIndex(tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                picture = if (withPicture) retriever.embeddedPicture else null,
            )
        } catch (e: RuntimeException) {
            // setDataSource throws IllegalArgumentException/RuntimeException on unsupported or corrupt files.
            Timber.w(e, "Unreadable audio file")
            AudioFileMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun readChapters(uri: Uri): List<Mp4Chapter> = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use(Mp4ChapterReader::read)
        } ?: emptyList()
    } catch (e: IOException) {
        Timber.w(e, "Cannot read chapters")
        emptyList()
    } catch (e: SecurityException) {
        Timber.w(e, "Cannot read chapters")
        emptyList()
    }

    private companion object {
        /** Values some encoders (e.g. LibriVox) write instead of leaving a tag empty. */
        val PLACEHOLDER_TAGS = setOf("unknown", "unknown artist", "<unknown>", "various artists")


        /** Parses "3" or "3/12" tag values. */
        fun parseIndex(value: String?): Int? = value?.substringBefore('/')?.trim()?.toIntOrNull()
    }
}
