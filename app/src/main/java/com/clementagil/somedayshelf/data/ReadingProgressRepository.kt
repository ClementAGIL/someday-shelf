package com.clementagil.somedayshelf.data

import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Ebook position and shelf transitions driven by reading (see CLAUDE.md decision 11). */
@Singleton
class ReadingProgressRepository @Inject constructor(
    private val bookDao: BookDao,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val saveLock = Mutex()
    private val lastSavedAt = HashMap<Long, Long>()

    suspend fun getBook(id: Long): BookEntity? = withContext(io) { bookDao.getById(id) }

    suspend fun markOpened(bookId: Long) = withContext(io) { bookDao.markOpened(bookId, System.currentTimeMillis()) }

    /**
     * Persists a reading position. [observedAtNanos] is `SystemClock.elapsedRealtimeNanos()` captured when
     * the position changed (monotonic for the whole process): a save that arrives after a newer one
     * (debounced save racing the final flush, or a previous reader screen) is dropped.
     */
    suspend fun saveProgress(
        bookId: Long,
        observedAtNanos: Long,
        locator: String,
        percent: Float,
        totalPages: Int?,
    ) = withContext(io) {
        saveLock.withLock {
            if (observedAtNanos <= (lastSavedAt[bookId] ?: Long.MIN_VALUE)) return@withLock
            lastSavedAt[bookId] = observedAtNanos
            val now = System.currentTimeMillis()
            val clamped = percent.coerceIn(0f, 1f)
            val previous = bookDao.getById(bookId)?.progressPercent ?: 0f
            bookDao.updateProgress(bookId, locator, clamped, totalPages, now)
            // Only *reaching* the end finishes a book. A book moved back to Reading now while its
            // position is still at the end must not jump straight back to Finished when it is opened.
            if (previous < FINISHED_THRESHOLD && clamped >= FINISHED_THRESHOLD) bookDao.finishIfReading(bookId, now)
        }
    }

    private companion object {
        const val FINISHED_THRESHOLD = 0.98f
    }
}
