package com.clementagil.somedayshelf.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.clementagil.somedayshelf.core.model.BookFormat
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.core.model.SessionType

// All timestamps are epoch milliseconds (UTC); local-date bucketing happens in Kotlin.

/** A SAF tree the user granted access to; scanned recursively for books and audio. */
@Entity(tableName = "library_folder", indices = [Index(value = ["treeUri"], unique = true)])
data class LibraryFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long? = null,
)

@Entity(
    tableName = "book",
    foreignKeys = [
        ForeignKey(
            entity = LibraryFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["fileUri"], unique = true), Index("folderId"), Index("status")],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long?,
    val title: String,
    val author: String?,
    /** SAF document URI (content://); files are never copied. */
    val fileUri: String,
    val format: BookFormat,
    /** Absolute path of the extracted cover in filesDir/covers, if any. */
    val coverPath: String? = null,
    /** File size and last-modified, used to skip metadata re-extraction on rescan. */
    val fileSize: Long,
    val fileLastModified: Long,
    val dateAdded: Long,
    val firstOpenedAt: Long? = null,
    val lastOpenedAt: Long? = null,
    /** Readium locator JSON (EPUB/CBZ), page index (PDF) or char offset (TXT). */
    val progressLocator: String? = null,
    @ColumnInfo(defaultValue = "0") val progressPercent: Float = 0f,
    val totalPages: Int? = null,
    val status: ReadingStatus = ReadingStatus.UNREAD,
    val finishedAt: Long? = null,
    /** EPUB dc:subject values, used for the genre badge. */
    val subjects: List<String> = emptyList(),
    /** True when the file disappeared from its folder; history is kept. */
    @ColumnInfo(defaultValue = "0") val isMissing: Boolean = false,
)

@Entity(
    tableName = "audiobook",
    foreignKeys = [
        ForeignKey(
            entity = LibraryFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["groupKey"], unique = true), Index("folderId"), Index("status")],
)
data class AudiobookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long?,
    /** Stable identity: the directory URI for multi-file books, the file URI for a loose file. */
    val groupKey: String,
    val title: String,
    val author: String?,
    val coverPath: String? = null,
    @ColumnInfo(defaultValue = "0") val totalDurationMs: Long = 0,
    val dateAdded: Long,
    val firstPlayedAt: Long? = null,
    val lastPlayedAt: Long? = null,
    val status: ReadingStatus = ReadingStatus.UNREAD,
    val finishedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val isMissing: Boolean = false,
)

/**
 * One playable unit of an audiobook. Multi-file books have one row per file; an M4B with
 * embedded chapters has one row per chapter sharing the same [fileUri] with clip offsets.
 */
@Entity(
    tableName = "audiobook_track",
    foreignKeys = [
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["id"],
            childColumns = ["audiobookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["audiobookId", "trackIndex"], unique = true)],
)
data class AudiobookTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val audiobookId: Long,
    val trackIndex: Int,
    val fileUri: String,
    val durationMs: Long,
    val chapterTitle: String? = null,
    @ColumnInfo(defaultValue = "0") val startOffsetMs: Long = 0,
    /** Null means "to the end of the file". */
    val endOffsetMs: Long? = null,
    val fileSize: Long,
    val fileLastModified: Long,
)

@Entity(
    tableName = "audiobook_progress",
    foreignKeys = [
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["id"],
            childColumns = ["audiobookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AudiobookProgressEntity(
    @PrimaryKey val audiobookId: Long,
    val currentTrackIndex: Int,
    val positionMs: Long,
    @ColumnInfo(defaultValue = "1.0") val playbackSpeed: Float = 1f,
    val updatedAt: Long,
)

/** Source of truth for every stat, recap and XP computation. */
@Entity(
    tableName = "reading_session",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = AudiobookEntity::class,
            parentColumns = ["id"],
            childColumns = ["audiobookId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("startedAt"), Index("bookId"), Index("audiobookId")],
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long?,
    val audiobookId: Long?,
    val type: SessionType,
    val startedAt: Long,
    val endedAt: Long,
    /** Ebook only: distinct forward page turns during the session. */
    val pagesRead: Int? = null,
    val durationMs: Long,
    @ColumnInfo(defaultValue = "0") val xpEarned: Int = 0,
)

/** Gamification state; always a single row with [id] = [SINGLETON_ID]. */
@Entity(tableName = "user_progress")
data class UserProgressEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val totalXp: Long = 0,
    val currentLevel: Int = 1,
    val currentStreakDays: Int = 0,
    val longestStreak: Int = 0,
    /** Local epoch-day of the last qualifying reading day. */
    val lastReadEpochDay: Long? = null,
    val streakFreezes: Int = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(tableName = "unlocked_badge")
data class UnlockedBadgeEntity(
    @PrimaryKey val badgeId: String,
    val unlockedAt: Long,
)
