package com.clementagil.somedayshelf.core.di

import android.content.Context
import androidx.room.Room
import com.clementagil.somedayshelf.core.database.SomedayShelfDatabase
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BadgeDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.LibraryFolderDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.database.dao.UserProgressDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SomedayShelfDatabase =
        Room.databaseBuilder(context, SomedayShelfDatabase::class.java, SomedayShelfDatabase.NAME)
            // Migrations are added here as the schema evolves; never fall back to destructive migration.
            .build()

    @Provides fun libraryFolderDao(db: SomedayShelfDatabase): LibraryFolderDao = db.libraryFolderDao()

    @Provides fun bookDao(db: SomedayShelfDatabase): BookDao = db.bookDao()

    @Provides fun audiobookDao(db: SomedayShelfDatabase): AudiobookDao = db.audiobookDao()

    @Provides fun readingSessionDao(db: SomedayShelfDatabase): ReadingSessionDao = db.readingSessionDao()

    @Provides fun userProgressDao(db: SomedayShelfDatabase): UserProgressDao = db.userProgressDao()

    @Provides fun badgeDao(db: SomedayShelfDatabase): BadgeDao = db.badgeDao()
}
