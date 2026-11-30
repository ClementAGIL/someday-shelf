package com.clementagil.somedayshelf.gamification

import com.clementagil.somedayshelf.core.database.SomedayShelfDatabase
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BadgeDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.database.dao.UserProgressDao
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.UnlockedBadgeEntity
import com.clementagil.somedayshelf.core.database.entity.UserProgressEntity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.di.DefaultDispatcher
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.core.model.SessionType
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** A book or audiobook that just reached the Finished shelf. */
data class FinishedBook(
    val key: String,
    val title: String,
    val author: String?,
    val coverPath: String?,
    val isAudio: Boolean,
    val finishedAt: Long,
    /** Titles of the books already on the shelf (up to a handful, most recent last). */
    val shelfNeighbours: List<String> = emptyList(),
)

/**
 * Keeps `user_progress` and each session's `xpEarned` in sync with the full history by recomputing
 * [GamificationEngine] whenever sessions or finished books change. Writes only what differs, so its
 * own writes settle immediately instead of looping.
 */
@Singleton
class GamificationRepository @Inject constructor(
    private val database: SomedayShelfDatabase,
    private val sessionDao: ReadingSessionDao,
    private val progressDao: UserProgressDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val badgeDao: BadgeDao,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
) {
    private val started = AtomicBoolean(false)

    /** Live state for the UI; the stored row is refreshed by [start]. */
    val progress: Flow<UserProgressEntity> = progressDao.observe().map { it ?: UserProgressEntity() }

    /** Unlocked badge ids with their unlock time. */
    val unlockedBadges: Flow<Map<String, Long>> = badgeDao.observeAll().map { list -> list.associate { it.badgeId to it.unlockedAt } }

    private val _celebrations = MutableSharedFlow<Celebration>(extraBufferCapacity = 16)

    /**
     * Things that happened while the app runs, in order: books and audiobooks that became finished
     * (manual mark, 98 % read, last track ended), then the badges unlocked. Not replayed; nothing is
     * emitted for what was already finished or unlocked when the app started.
     */
    val celebrations: SharedFlow<Celebration> = _celebrations.asSharedFlow()

    /** Keys of the items finished at the previous recomputation; null before the first one. */
    private var knownFinished: Set<String>? = null

    /** Idempotent: starts the background synchronisation once per process. */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return
        appScope.launch {
            combine(sessionDao.observeAll(), bookDao.observeAll(), audiobookDao.observeAll()) { sessions, books, audiobooks ->
                Triple(sessions, books, audiobooks)
            }
                // Sessions are heartbeat-updated every 30 s while reading: no need to recompute on each write burst.
                .debounce(RECOMPUTE_DEBOUNCE_MS)
                .collect { (sessions, books, audiobooks) ->
                    val zone = ZoneId.systemDefault()
                    val finished = books.count { it.status == ReadingStatus.FINISHED } +
                        audiobooks.count { it.status == ReadingStatus.FINISHED }
                    val (state, earned) = withContext(compute) {
                        val state = GamificationEngine.compute(sessions, finished, LocalDate.now(zone), zone)
                        val inputs = BadgeInputs(
                            sessionCount = sessions.size,
                            readingMs = sessions.filter { it.type == SessionType.EBOOK }.sumOf { it.durationMs },
                            listeningMs = sessions.filter { it.type == SessionType.AUDIOBOOK }.sumOf { it.durationMs },
                            longestStreakDays = state.longestStreakDays,
                            books = books,
                            audiobooks = audiobooks,
                        )
                        state to BadgeEvaluator.earned(inputs)
                    }
                    persist(state, sessions.associate { it.id to it.xpEarned })
                    // The book celebration comes before the badges it may have unlocked.
                    announceFinished(books, audiobooks)
                    unlock(earned)
                }
        }
    }

    private suspend fun persist(state: GamificationState, storedXp: Map<Long, Int>) {
        val changedXp = state.sessionXp.filter { (id, xp) -> storedXp[id] != xp }
        val row = UserProgressEntity(
            totalXp = state.totalXp,
            currentLevel = state.level,
            currentStreakDays = state.currentStreakDays,
            longestStreak = state.longestStreakDays,
            lastReadEpochDay = state.lastReadDay?.toEpochDay(),
            streakFreezes = state.streakFreezes,
        )
        val stored = progressDao.get()
        if (changedXp.isEmpty() && stored == row) return
        database.withTransaction {
            changedXp.forEach { (id, xp) -> sessionDao.setXp(id, xp) }
            if (stored != row) progressDao.upsert(row)
        }
    }

    private fun announceFinished(books: List<BookEntity>, audiobooks: List<AudiobookEntity>) {
        val finished = books.filter { it.status == ReadingStatus.FINISHED }.map { book ->
            FinishedBook("book-${book.id}", book.title, book.author, book.coverPath, isAudio = false, book.finishedAt ?: 0L)
        } + audiobooks.filter { it.status == ReadingStatus.FINISHED }.map { audiobook ->
            FinishedBook("audio-${audiobook.id}", audiobook.title, audiobook.author, audiobook.coverPath, isAudio = true, audiobook.finishedAt ?: 0L)
        }
        val known = knownFinished
        knownFinished = finished.mapTo(HashSet()) { it.key }
        if (known == null) return
        val fresh = finished.filter { it.key !in known }
        if (fresh.isEmpty()) return
        // Neighbours on the shelf: the books finished before, most recent last.
        val shelf = finished.filter { it.key in known }.sortedBy { it.finishedAt }.takeLast(SHELF_NEIGHBOURS).map { it.title }
        fresh.forEach { _celebrations.tryEmit(Celebration.BookFinished(it.copy(shelfNeighbours = shelf))) }
    }

    /** Books finished and badges unlocked after [sinceMs], oldest first. */
    suspend fun happenedSince(sinceMs: Long): AwayNews {
        val books = bookDao.observeAll().first()
            .filter { it.status == ReadingStatus.FINISHED && (it.finishedAt ?: 0L) > sinceMs }
            .map { FinishedBook("book-${it.id}", it.title, it.author, it.coverPath, isAudio = false, it.finishedAt ?: 0L) }
        val audiobooks = audiobookDao.observeAll().first()
            .filter { it.status == ReadingStatus.FINISHED && (it.finishedAt ?: 0L) > sinceMs }
            .map { FinishedBook("audio-${it.id}", it.title, it.author, it.coverPath, isAudio = true, it.finishedAt ?: 0L) }
        val badges = badgeDao.observeAll().first()
            .filter { it.unlockedAt > sinceMs }
            .mapNotNull { row -> Badge.byId(row.badgeId)?.let { Celebration.BadgeUnlocked(it, row.unlockedAt) } }
        return AwayNews((books + audiobooks).sortedBy { it.finishedAt }, badges.sortedBy { it.unlockedAt })
    }

    /** Badges are never revoked: only newly earned ones are inserted. */
    private suspend fun unlock(earned: Set<Badge>) {
        val already = badgeDao.getUnlockedIds().toSet()
        val now = System.currentTimeMillis()
        val fresh = earned.filter { it.id !in already }
        fresh.forEach { badgeDao.insert(UnlockedBadgeEntity(it.id, now)) }
        fresh.forEach { _celebrations.tryEmit(Celebration.BadgeUnlocked(it, now)) }
    }

    private companion object {
        const val RECOMPUTE_DEBOUNCE_MS = 1_000L
        const val SHELF_NEIGHBOURS = 6
    }
}
