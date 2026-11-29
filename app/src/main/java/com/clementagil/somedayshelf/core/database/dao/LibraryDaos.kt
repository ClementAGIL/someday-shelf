package com.clementagil.somedayshelf.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookProgressEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookTrackEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.database.entity.LibraryFolderEntity
import com.clementagil.somedayshelf.core.model.ReadingStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryFolderDao {
    @Query("SELECT * FROM library_folder ORDER BY displayName COLLATE NOCASE")
    fun observeAll(): Flow<List<LibraryFolderEntity>>

    @Query("SELECT * FROM library_folder")
    suspend fun getAll(): List<LibraryFolderEntity>

    @Query("SELECT * FROM library_folder WHERE treeUri = :treeUri")
    suspend fun getByTreeUri(treeUri: String): LibraryFolderEntity?

    @Insert
    suspend fun insert(folder: LibraryFolderEntity): Long

    @Query("UPDATE library_folder SET lastScannedAt = :at WHERE id = :id")
    suspend fun setLastScanned(id: Long, at: Long)

    @Query("DELETE FROM library_folder WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface BookDao {
    @Query("SELECT * FROM book")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM book WHERE id = :id")
    fun observeById(id: Long): Flow<BookEntity?>

    @Query("SELECT * FROM book WHERE id = :id")
    suspend fun getById(id: Long): BookEntity?

    @Query("SELECT * FROM book WHERE folderId = :folderId")
    suspend fun getForFolder(folderId: Long): List<BookEntity>

    @Insert
    suspend fun insert(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Query(
        "UPDATE book SET progressLocator = :locator, progressPercent = :percent, " +
            "totalPages = COALESCE(:totalPages, totalPages), lastOpenedAt = :at WHERE id = :id",
    )
    suspend fun updateProgress(id: Long, locator: String, percent: Float, totalPages: Int?, at: Long)

    @Query("UPDATE book SET status = :status, finishedAt = :finishedAt WHERE id = :id")
    suspend fun setStatus(id: Long, status: ReadingStatus, finishedAt: Long?)

    /** Opening a book moves it from Someday to Reading now and stamps first/last opened. */
    @Query(
        "UPDATE book SET lastOpenedAt = :now, firstOpenedAt = COALESCE(firstOpenedAt, :now), " +
            "status = CASE WHEN status = 'UNREAD' THEN 'READING' ELSE status END WHERE id = :id",
    )
    suspend fun markOpened(id: Long, now: Long)

    @Query("SELECT COUNT(*) FROM book WHERE status = 'FINISHED'")
    fun observeFinishedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM book WHERE status = 'FINISHED' AND finishedAt >= :fromMs AND finishedAt < :toMs")
    suspend fun countFinishedBetween(fromMs: Long, toMs: Long): Int

    @Query("SELECT * FROM book WHERE status = 'READING' AND isMissing = 0 ORDER BY lastOpenedAt DESC LIMIT 1")
    suspend fun mostRecentInProgress(): BookEntity?

    /** Automatic completion only applies to books on the Reading now shelf. */
    @Query("UPDATE book SET status = 'FINISHED', finishedAt = :now WHERE id = :id AND status = 'READING'")
    suspend fun finishIfReading(id: Long, now: Long)

    @Query("UPDATE book SET isMissing = :missing WHERE id IN (:ids)")
    suspend fun setMissing(ids: List<Long>, missing: Boolean)

    @Query("DELETE FROM book WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM book WHERE folderId = :folderId")
    suspend fun deleteForFolder(folderId: Long)
}

@Dao
interface AudiobookDao {
    @Query("SELECT * FROM audiobook")
    fun observeAll(): Flow<List<AudiobookEntity>>

    @Query("SELECT * FROM audiobook WHERE id = :id")
    fun observeById(id: Long): Flow<AudiobookEntity?>

    @Query("SELECT * FROM audiobook WHERE id = :id")
    suspend fun getById(id: Long): AudiobookEntity?

    @Query("SELECT * FROM audiobook WHERE folderId = :folderId")
    suspend fun getForFolder(folderId: Long): List<AudiobookEntity>

    @Query("SELECT * FROM audiobook_track WHERE audiobookId = :audiobookId ORDER BY trackIndex")
    suspend fun getTracks(audiobookId: Long): List<AudiobookTrackEntity>

    @Insert
    suspend fun insert(audiobook: AudiobookEntity): Long

    @Update
    suspend fun update(audiobook: AudiobookEntity)

    @Insert
    suspend fun insertTracks(tracks: List<AudiobookTrackEntity>)

    @Query("DELETE FROM audiobook_track WHERE audiobookId = :audiobookId")
    suspend fun deleteTracks(audiobookId: Long)

    /** Replaces the whole track list atomically (used when a rescan finds changed files). */
    @Transaction
    suspend fun replaceTracks(audiobookId: Long, tracks: List<AudiobookTrackEntity>) {
        deleteTracks(audiobookId)
        insertTracks(tracks)
    }

    @Query("UPDATE audiobook SET status = :status, finishedAt = :finishedAt WHERE id = :id")
    suspend fun setStatus(id: Long, status: ReadingStatus, finishedAt: Long?)

    @Query("UPDATE audiobook SET isMissing = :missing WHERE id IN (:ids)")
    suspend fun setMissing(ids: List<Long>, missing: Boolean)

    @Query("DELETE FROM audiobook WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM audiobook WHERE folderId = :folderId")
    suspend fun deleteForFolder(folderId: Long)

    @Query("SELECT * FROM audiobook_progress WHERE audiobookId = :audiobookId")
    suspend fun getProgress(audiobookId: Long): AudiobookProgressEntity?

    @Query("SELECT * FROM audiobook_progress")
    fun observeAllProgress(): Flow<List<AudiobookProgressEntity>>

    @Upsert
    suspend fun upsertProgress(progress: AudiobookProgressEntity)

    @Query("SELECT COUNT(*) FROM audiobook WHERE status = 'FINISHED'")
    fun observeFinishedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM audiobook WHERE status = 'FINISHED' AND finishedAt >= :fromMs AND finishedAt < :toMs")
    suspend fun countFinishedBetween(fromMs: Long, toMs: Long): Int

    @Query("SELECT * FROM audiobook WHERE status = 'READING' AND isMissing = 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun mostRecentInProgress(): AudiobookEntity?

    @Query("UPDATE audiobook SET status = 'FINISHED', finishedAt = :now WHERE id = :id AND status = 'READING'")
    suspend fun finishIfReading(id: Long, now: Long)

    /** The audiobook played most recently (for system "resume playback"). */
    @Query("SELECT * FROM audiobook_progress ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getMostRecentProgress(): AudiobookProgressEntity?

    /** Starting playback moves the audiobook to Reading now and stamps first/last played. */
    @Query(
        "UPDATE audiobook SET lastPlayedAt = :now, firstPlayedAt = COALESCE(firstPlayedAt, :now), " +
            "status = CASE WHEN status = 'UNREAD' THEN 'READING' ELSE status END WHERE id = :id",
    )
    suspend fun markPlayed(id: Long, now: Long)

    /** Listened time per audiobook: full duration of the tracks before the current one + position. */
    @Query(
        "SELECT p.audiobookId AS audiobookId, p.positionMs + COALESCE((SELECT SUM(t.durationMs) FROM audiobook_track t " +
            "WHERE t.audiobookId = p.audiobookId AND t.trackIndex < p.currentTrackIndex), 0) AS listenedMs " +
            "FROM audiobook_progress p",
    )
    fun observeListened(): Flow<List<AudiobookListened>>
}

data class AudiobookListened(val audiobookId: Long, val listenedMs: Long)
