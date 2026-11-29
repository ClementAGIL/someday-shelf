package com.clementagil.somedayshelf.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BadgeDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.LibraryFolderDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.database.dao.UserProgressDao
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookProgressEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookTrackEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.database.entity.LibraryFolderEntity
import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import com.clementagil.somedayshelf.core.database.entity.UnlockedBadgeEntity
import com.clementagil.somedayshelf.core.database.entity.UserProgressEntity

/**
 * Schema changes MUST bump [version] and ship a migration (see CLAUDE.md): the app is used on a
 * real device during development and destructive migrations would wipe the user's library.
 */
@Database(
    entities = [
        LibraryFolderEntity::class,
        BookEntity::class,
        AudiobookEntity::class,
        AudiobookTrackEntity::class,
        AudiobookProgressEntity::class,
        ReadingSessionEntity::class,
        UserProgressEntity::class,
        UnlockedBadgeEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class SomedayShelfDatabase : RoomDatabase() {
    abstract fun libraryFolderDao(): LibraryFolderDao
    abstract fun bookDao(): BookDao
    abstract fun audiobookDao(): AudiobookDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun userProgressDao(): UserProgressDao
    abstract fun badgeDao(): BadgeDao

    companion object {
        const val NAME = "someday_shelf.db"
    }
}
