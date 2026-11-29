package com.clementagil.somedayshelf.library.scan

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.util.Log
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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Synchronises the database with the files present in every library folder:
 * new files are inserted, changed files updated, vanished files flagged missing (history kept).
 */
@Singleton
class LibraryScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val folderDao: LibraryFolderDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val walker: DocumentTreeWalker,
) {
    suspend fun scanAll() {
        val granted = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()
        for (folder in folderDao.getAll()) {
            // Without access we cannot tell deleted files from unreadable ones: leave the folder as is.
            if (folder.treeUri !in granted) continue
            try {
                scanFolder(folder)
            } catch (e: IOException) {
                Log.w(TAG, "Folder ${folder.id} could not be listed; skipped", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Folder ${folder.id} access denied; skipped", e)
            } catch (e: SQLiteConstraintException) {
                // The folder was removed while being scanned.
                Log.w(TAG, "Folder ${folder.id} changed during scan; skipped", e)
            }
        }
    }

    private suspend fun scanFolder(folder: LibraryFolderEntity) {
        val files = walker.walk(folder.treeUri.toUri(), folder.displayName)
        syncBooks(folder, files.filter { BookFormat.fromExtension(it.extension) != null })
        syncAudiobooks(folder, files.filter { it.extension in AUDIO_EXTENSIONS })
        folderDao.setLastScanned(folder.id, System.currentTimeMillis())
    }

    private suspend fun syncBooks(folder: LibraryFolderEntity, files: List<ScannedFile>) {
        val existing = bookDao.getForFolder(folder.id).associateBy { it.fileUri }
        val seen = HashSet<String>(files.size)
        val now = System.currentTimeMillis()
        for (file in files) {
            val format = BookFormat.fromExtension(file.extension) ?: continue
            if (format == BookFormat.TXT && file.size > MAX_TXT_BYTES) continue
            val uri = file.uri.toString()
            seen += uri
            val old = existing[uri]
            when {
                old == null -> bookDao.insert(
                    BookEntity(
                        folderId = folder.id,
                        title = titleFromFileName(file.name),
                        author = null,
                        fileUri = uri,
                        format = format,
                        fileSize = file.size,
                        fileLastModified = file.lastModified,
                        dateAdded = now,
                    ),
                )
                old.isMissing || old.fileSize != file.size || old.fileLastModified != file.lastModified ->
                    bookDao.update(old.copy(isMissing = false, fileSize = file.size, fileLastModified = file.lastModified))
            }
        }
        val gone = existing.values.filter { it.fileUri !in seen && !it.isMissing }.map { it.id }
        if (gone.isNotEmpty()) bookDao.setMissing(gone, true)
    }

    private suspend fun syncAudiobooks(folder: LibraryFolderEntity, files: List<ScannedFile>) {
        val existing = audiobookDao.getForFolder(folder.id).associateBy { it.groupKey }
        val now = System.currentTimeMillis()
        // A directory of audio files is one audiobook. A loose file in the picked folder, and any M4B
        // (a complete audiobook by convention, often many per directory), is a book on its own.
        val groups = files.groupBy { if (it.isStandalone) it.uri.toString() else it.parentUri.toString() }

        for ((groupKey, groupFiles) in groups) {
            val sorted = groupFiles.sortedWith(compareBy(NaturalOrderComparator) { it.name })
            val old = existing[groupKey]
            if (old == null) {
                val first = sorted.first()
                val id = audiobookDao.insert(
                    AudiobookEntity(
                        folderId = folder.id,
                        groupKey = groupKey,
                        title = if (first.isStandalone) titleFromFileName(first.name) else first.parentName,
                        author = null,
                        dateAdded = now,
                    ),
                )
                audiobookDao.insertTracks(sorted.toTracks(id))
            } else {
                val stored = audiobookDao.getTracks(old.id)
                if (stored.signature() != sorted.signature()) {
                    audiobookDao.replaceTracks(old.id, sorted.toTracks(old.id))
                }
                if (old.isMissing) audiobookDao.update(old.copy(isMissing = false))
            }
        }
        val gone = existing.values.filter { it.groupKey !in groups && !it.isMissing }.map { it.id }
        if (gone.isNotEmpty()) audiobookDao.setMissing(gone, true)
    }

    private fun List<ScannedFile>.toTracks(audiobookId: Long) = mapIndexed { index, f ->
        AudiobookTrackEntity(
            audiobookId = audiobookId,
            trackIndex = index,
            fileUri = f.uri.toString(),
            durationMs = 0,
            fileSize = f.size,
            fileLastModified = f.lastModified,
        )
    }

    /** Identity of a track list on disk: same files, same sizes, same timestamps. */
    @JvmName("scannedSignature")
    private fun List<ScannedFile>.signature() = map { Triple(it.uri.toString(), it.size, it.lastModified) }

    @JvmName("storedSignature")
    private fun List<AudiobookTrackEntity>.signature() =
        map { Triple(it.fileUri, it.fileSize, it.fileLastModified) }.distinct()

    private val ScannedFile.isStandalone: Boolean get() = isAtRoot || extension == "m4b"

    private companion object {
        const val TAG = "LibraryScanner"
        const val MAX_TXT_BYTES = 10L * 1024 * 1024

        fun titleFromFileName(name: String): String =
            name.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { name }
    }
}
