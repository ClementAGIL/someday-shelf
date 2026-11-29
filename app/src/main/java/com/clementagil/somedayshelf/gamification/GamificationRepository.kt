package com.clementagil.somedayshelf.gamification

import com.clementagil.somedayshelf.core.database.SomedayShelfDatabase
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.database.dao.UserProgressDao
import com.clementagil.somedayshelf.core.database.entity.UserProgressEntity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.di.DefaultDispatcher
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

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
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
) {
    private val started = AtomicBoolean(false)

    /** Live state for the UI; the stored row is refreshed by [start]. */
    val progress: Flow<UserProgressEntity> = progressDao.observe().map { it ?: UserProgressEntity() }

    /** Idempotent: starts the background synchronisation once per process. */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return
        appScope.launch {
            combine(sessionDao.observeAll(), bookDao.observeFinishedCount(), audiobookDao.observeFinishedCount()) { sessions, books, audiobooks ->
                sessions to books + audiobooks
            }
                // Sessions are heartbeat-updated every 30 s while reading: no need to recompute on each write burst.
                .debounce(RECOMPUTE_DEBOUNCE_MS)
                .collect { (sessions, finished) ->
                    val zone = ZoneId.systemDefault()
                    val state = withContext(compute) { GamificationEngine.compute(sessions, finished, LocalDate.now(zone), zone) }
                    persist(state, sessions.associate { it.id to it.xpEarned })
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

    private companion object {
        const val RECOMPUTE_DEBOUNCE_MS = 1_000L
    }
}
