package com.clementagil.somedayshelf.library.scan

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import androidx.core.net.toUri
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.LibraryFolderDao
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookTrackEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.database.entity.LibraryFolderEntity
import com.clementagil.somedayshelf.core.model.AUDIO_EXTENSIONS
import com.clementagil.somedayshelf.core.model.BookFormat
import com.clementagil.somedayshelf.core.util.NaturalOrderComparator
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.library.metadata.AudioFileMetadata
import com.clementagil.somedayshelf.library.metadata.AudioMetadataExtractor
import com.clementagil.somedayshelf.library.metadata.BookMetadata
import com.clementagil.somedayshelf.library.metadata.BookMetadataExtractor
import com.clementagil.somedayshelf.library.metadata.CoverStore
import com.clementagil.somedayshelf.library.metadata.Mp4Chapter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

/**
 * Synchronises the database with the files present in every library folder:
 * new files are inserted with their metadata, changed files re-extracted, vanished files flagged
 * missing (history kept). Bumping [METADATA_VERSION] re-extracts everything once.
 */
@Singleton
class LibraryScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val folderDao: LibraryFolderDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val walker: DocumentTreeWalker,
    private val bookMetadata: BookMetadataExtractor,
    private val audioMetadata: AudioMetadataExtractor,
    private val coverStore: CoverStore,
    private val settings: SettingsRepository,
) {
    suspend fun scanAll() {
        val forceRefresh = settings.getMetadataVersion() < METADATA_VERSION
        val granted = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()
        var allScanned = true
        for (folder in folderDao.getAll()) {
            // Without access we cannot tell deleted files from unreadable ones: leave the folder as is.
            if (folder.treeUri !in granted) {
                allScanned = false
                continue
            }
            try {
                scanFolder(folder, forceRefresh)
            } catch (e: IOException) {
                allScanned = false
                Timber.w(e, "Folder ${folder.id} could not be listed; skipped")
            } catch (e: SecurityException) {
                allScanned = false
                Timber.w(e, "Folder ${folder.id} access denied; skipped")
            } catch (e: SQLiteConstraintException) {
                allScanned = false
                // The folder was removed while being scanned.
                Timber.w(e, "Folder ${folder.id} changed during scan; skipped")
            }
        }
        if (forceRefresh && allScanned) settings.setMetadataVersion(METADATA_VERSION)
    }

    private suspend fun scanFolder(folder: LibraryFolderEntity, forceRefresh: Boolean) {
        val files = walker.walk(folder.treeUri.toUri(), folder.displayName)
        syncBooks(folder, files.filter { BookFormat.fromExtension(it.extension) != null }, forceRefresh)
        val folderImages = files.filter { it.isFolderImage }.associateBy { it.parentUri }
        syncAudiobooks(folder, files.filter { it.extension in AUDIO_EXTENSIONS }, folderImages, forceRefresh)
        folderDao.setLastScanned(folder.id, System.currentTimeMillis())
    }

    // --- Books --------------------------------------------------------------------------------------

    private suspend fun syncBooks(folder: LibraryFolderEntity, files: List<ScannedFile>, forceRefresh: Boolean) {
        val existing = bookDao.getForFolder(folder.id).associateBy { it.fileUri }
        val seen = HashSet<String>(files.size)
        val now = System.currentTimeMillis()
        for (file in files) {
            val format = BookFormat.fromExtension(file.extension) ?: continue
            if (format == BookFormat.TXT && file.size > MAX_TXT_BYTES) continue
            val uri = file.uri.toString()
            seen += uri
            val old = existing[uri]
            if (old == null) {
                val draft = BookEntity(
                    folderId = folder.id,
                    title = titleFromFileName(file.name),
                    author = null,
                    fileUri = uri,
                    format = format,
                    fileSize = file.size,
                    fileLastModified = file.lastModified,
                    dateAdded = now,
                )
                // Extract before inserting: a row written first and filled in afterwards would keep its
                // file-name title forever if the scan were cancelled in between (later scans only
                // re-extract changed files). The cover file is named after the row id, so it comes last.
                val meta = extractMetadata(file, format)
                val id = bookDao.insert(draft.withMetadata(meta, file.name))
                val coverPath = meta.cover?.let { coverStore.save("book_$id", it) }
                if (coverPath != null) bookDao.updateCover(id, coverPath)
            } else if (forceRefresh || old.isMissing || old.fileSize != file.size || old.fileLastModified != file.lastModified) {
                val updated = old.copy(isMissing = false, fileSize = file.size, fileLastModified = file.lastModified)
                // A reappearing, unchanged file keeps its metadata; only real changes are re-extracted.
                val contentChanged = forceRefresh || old.fileSize != file.size || old.fileLastModified != file.lastModified
                bookDao.update(if (contentChanged) withMetadata(updated, file) else updated)
            }
        }
        val gone = existing.values.filter { it.fileUri !in seen && !it.isMissing }.map { it.id }
        if (gone.isNotEmpty()) bookDao.setMissing(gone, true)
    }

    /** Re-extracts the metadata of an existing row, replacing its cover if a new one was found. */
    private suspend fun withMetadata(book: BookEntity, file: ScannedFile): BookEntity {
        val meta = extractMetadata(file, book.format)
        val coverPath = meta.cover?.let { coverStore.save("book_${book.id}", it) }
        if (coverPath != null) coverStore.delete(listOf(book.coverPath))
        return book.withMetadata(meta, file.name).copy(coverPath = coverPath ?: book.coverPath)
    }

    private suspend fun extractMetadata(file: ScannedFile, format: BookFormat): BookMetadata = try {
        bookMetadata.extract(file.uri, format)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // A parser bug on one file must not abort the folder.
        Timber.w(e, "Metadata extraction crashed")
        BookMetadata()
    }

    /** Text metadata only; the cover is stored separately because its file is named after the row id. */
    private fun BookEntity.withMetadata(meta: BookMetadata, fileName: String) = copy(
        title = meta.title ?: titleFromFileName(fileName),
        author = meta.author,
        subjects = meta.subjects,
        totalPages = meta.totalPages ?: totalPages,
    )

    // --- Audiobooks ----------------------------------------------------------------------------------

    private suspend fun syncAudiobooks(
        folder: LibraryFolderEntity,
        files: List<ScannedFile>,
        folderImages: Map<Uri, ScannedFile>,
        forceRefresh: Boolean,
    ) {
        val existing = audiobookDao.getForFolder(folder.id).associateBy { it.groupKey }
        val now = System.currentTimeMillis()
        // A directory of audio files is one audiobook. A loose file in the picked folder, and any M4B
        // (a complete audiobook by convention, often many per directory), is a book on its own.
        val groups = files.groupBy { if (it.isStandalone) it.uri.toString() else it.parentUri.toString() }

        for ((groupKey, groupFiles) in groups) {
            val old = existing[groupKey]
            if (old != null && !forceRefresh && audiobookDao.getTracks(old.id).signature() == groupFiles.signatureSet()) {
                if (old.isMissing) audiobookDao.update(old.copy(isMissing = false))
                continue
            }
            val built = try {
                buildAudiobook(groupFiles)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Audiobook extraction crashed")
                continue
            }
            val base = old ?: AudiobookEntity(
                folderId = folder.id,
                groupKey = groupKey,
                title = built.title,
                author = built.author,
                dateAdded = now,
            )
            val id = if (old == null) audiobookDao.insert(base) else old.id
            val coverPath = built.coverBytes?.let { coverStore.save("audio_$id", it) }
                ?: folderImages[groupFiles.first().parentUri]?.takeUnless { groupFiles.first().isStandalone }
                    ?.let { readImage(it.uri) }?.let { coverStore.save("audio_$id", it) }
            if (coverPath != null) coverStore.delete(listOf(old?.coverPath))
            audiobookDao.update(
                base.copy(
                    id = id,
                    title = built.title,
                    author = built.author,
                    totalDurationMs = built.tracks.sumOf { it.durationMs },
                    coverPath = coverPath ?: old?.coverPath,
                    isMissing = false,
                ),
            )
            audiobookDao.replaceTracks(id, built.tracks.map { it.copy(audiobookId = id) })
        }
        val gone = existing.values.filter { it.groupKey !in groups && !it.isMissing }.map { it.id }
        if (gone.isNotEmpty()) audiobookDao.setMissing(gone, true)
    }

    private class BuiltAudiobook(
        val title: String,
        val author: String?,
        val tracks: List<AudiobookTrackEntity>,
        val coverBytes: ByteArray?,
    )

    private fun buildAudiobook(groupFiles: List<ScannedFile>): BuiltAudiobook {
        val natural = groupFiles.sortedWith(compareBy(NaturalOrderComparator) { it.name })
        // Only the first file's embedded art is kept in memory.
        val metas = natural.mapIndexed { i, f -> f to audioMetadata.extract(f.uri, withPicture = i == 0) }.toMap()
        val ordered = if (metas.values.all { it.trackNumber != null }) {
            natural.sortedWith(compareBy({ metas.getValue(it).discNumber ?: 0 }, { metas.getValue(it).trackNumber }))
        } else {
            natural
        }
        val first = ordered.first()
        val firstMeta = metas.getValue(first)

        val chapters = if (ordered.size == 1 && first.extension in CHAPTERED_EXTENSIONS) {
            validChapters(audioMetadata.readChapters(first.uri), firstMeta.durationMs)
        } else {
            emptyList()
        }
        val tracks = if (chapters.isNotEmpty()) {
            chapterTracks(first, firstMeta.durationMs, chapters)
        } else {
            ordered.mapIndexed { index, f -> fileTrack(index, f, metas.getValue(f)) }
        }
        // The folder name is the user's own label for a multi-file book (album tags are often a
        // collection name, e.g. LibriVox "Weekly Poetry"); tags are only trusted for standalone files.
        val title = if (first.isStandalone) {
            firstMeta.album ?: firstMeta.title ?: titleFromFileName(first.name)
        } else {
            first.parentName
        }
        return BuiltAudiobook(title, firstMeta.artist, tracks, metas.values.firstNotNullOfOrNull { it.picture })
    }

    /** Keeps chapters only when they form a usable, strictly increasing list inside the file. */
    private fun validChapters(chapters: List<Mp4Chapter>, durationMs: Long): List<Mp4Chapter> {
        if (durationMs <= 0) return emptyList()
        val inRange = chapters.filter { it.startMs in 0 until durationMs }
        val increasing = inRange.zipWithNext().all { (a, b) -> b.startMs > a.startMs }
        if (inRange.size < 2 || !increasing) return emptyList()
        // Never skip audio before the first marker.
        return listOf(inRange.first().copy(startMs = 0)) + inRange.drop(1)
    }

    private fun chapterTracks(file: ScannedFile, durationMs: Long, chapters: List<Mp4Chapter>) =
        chapters.mapIndexed { index, chapter ->
            val end = chapters.getOrNull(index + 1)?.startMs
            AudiobookTrackEntity(
                audiobookId = 0,
                trackIndex = index,
                fileUri = file.uri.toString(),
                durationMs = (end ?: durationMs) - chapter.startMs,
                chapterTitle = chapter.title,
                startOffsetMs = chapter.startMs,
                endOffsetMs = end,
                fileSize = file.size,
                fileLastModified = file.lastModified,
            )
        }

    private fun fileTrack(index: Int, file: ScannedFile, meta: AudioFileMetadata) = AudiobookTrackEntity(
        audiobookId = 0,
        trackIndex = index,
        fileUri = file.uri.toString(),
        durationMs = meta.durationMs,
        chapterTitle = meta.title,
        fileSize = file.size,
        fileLastModified = file.lastModified,
    )

    private fun readImage(uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytesCompat(MAX_IMAGE_BYTES + 1)
            bytes.takeIf { it.size <= MAX_IMAGE_BYTES }
        }
    } catch (e: IOException) {
        Timber.w(e, "Cannot read folder image")
        null
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** Identity of a track list on disk: same files, same sizes, same timestamps (order-insensitive). */
    private fun List<ScannedFile>.signatureSet() = map { Triple(it.uri.toString(), it.size, it.lastModified) }.toSet()

    private fun List<AudiobookTrackEntity>.signature() = map { Triple(it.fileUri, it.fileSize, it.fileLastModified) }.toSet()

    private val ScannedFile.isStandalone: Boolean get() = isAtRoot || extension == "m4b"

    private val ScannedFile.isFolderImage: Boolean
        get() = extension in IMAGE_EXTENSIONS && name.substringBeforeLast('.').lowercase() in FOLDER_IMAGE_NAMES

    companion object {
        /** Bump when extraction logic improves so existing libraries are re-extracted once. */
        const val METADATA_VERSION = 3
        private const val MAX_TXT_BYTES = 10L * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
        private val CHAPTERED_EXTENSIONS = setOf("m4b", "m4a")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        private val FOLDER_IMAGE_NAMES = setOf("cover", "folder", "front", "albumart")

        private fun titleFromFileName(name: String): String =
            name.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { name }
    }
}
