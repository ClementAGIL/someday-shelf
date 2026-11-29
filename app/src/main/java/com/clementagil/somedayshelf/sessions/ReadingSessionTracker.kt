package com.clementagil.somedayshelf.sessions

import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.model.SessionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What a session is about. */
sealed interface SessionTarget {
    data class Ebook(val bookId: Long) : SessionTarget
    data class Audiobook(val audiobookId: Long) : SessionTarget
}

/**
 * Records [ReadingSessionEntity] rows for one reader/player (see CLAUDE.md decision 10).
 *
 * - Ebooks: time only counts while pages are being turned. After [IDLE_CUTOFF_MS] without a turn
 *   the session is closed at the last turn; the next turn opens a new one.
 * - Audiobooks ([continuous]): the whole playing period counts.
 * - A row is written once the session reaches [MIN_SESSION_MS] and refreshed every [HEARTBEAT_MS], so a
 *   crash loses at most one heartbeat; shorter sessions are never stored.
 *
 * Events are processed strictly in call order by a single consumer (an actor), so no locking is
 * needed and e.g. a quick start/stop can never be reordered. Work runs on the application scope:
 * a session is still closed properly after the owning screen is gone. Call [release] when done.
 */
class ReadingSessionTracker internal constructor(
    private val target: SessionTarget,
    private val dao: ReadingSessionDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    private sealed interface Event {
        data object Start : Event
        data object Stop : Event
        data class Page(val position: Int?) : Event
        data object Tick : Event
    }

    private class ActiveSession(val startedAt: Long) {
        var lastActivityAt: Long = startedAt
        var rowId: Long? = null
        var pages = 0
        var startPosition: Int? = null
        val visitedPositions = HashSet<Int>()
    }

    private val continuous = target is SessionTarget.Audiobook
    private val events = Channel<Event>(Channel.UNLIMITED)
    private var running = false
    private var session: ActiveSession? = null
    private var heartbeat: Job? = null

    init {
        scope.launch {
            for (event in events) handle(event)
            heartbeat?.cancel()
        }
    }

    /** The reader is in the foreground (ebook) or playback started (audiobook). */
    fun start() {
        events.trySend(Event.Start)
    }

    /** The reader went to background / playback paused or stopped. */
    fun stop() {
        events.trySend(Event.Stop)
    }

    /** A page turn or jump (ebooks). [position] identifies the page for page counting. */
    fun onPageChanged(position: Int?) {
        events.trySend(Event.Page(position))
    }

    /** Closes any open session, then stops the tracker. Further calls are ignored. */
    fun release() {
        events.trySend(Event.Stop)
        events.close()
    }

    private suspend fun handle(event: Event) {
        val now = clock()
        when (event) {
            Event.Start -> if (!running) {
                running = true
                session = ActiveSession(now)
                startHeartbeat()
            }
            Event.Stop -> if (running) {
                running = false
                session?.let { s ->
                    val end = if (continuous || now - s.lastActivityAt <= IDLE_CUTOFF_MS) now else s.lastActivityAt
                    close(s, end)
                }
                session = null
                heartbeat?.cancel()
                heartbeat = null
            }
            is Event.Page -> if (running) onPage(event.position, now)
            Event.Tick -> if (running) onTick(now)
        }
    }

    private suspend fun onPage(position: Int?, now: Long) {
        var s = session
        if (s != null && now - s.lastActivityAt > IDLE_CUTOFF_MS) {
            close(s, s.lastActivityAt)
            s = null
        }
        if (s == null) s = ActiveSession(now).also { session = it }
        s.lastActivityAt = now
        if (position == null) return
        val start = s.startPosition
        if (start == null) {
            s.startPosition = position
            s.visitedPositions += position
        } else if (s.visitedPositions.add(position) && position > start) {
            s.pages++
        }
    }

    private suspend fun onTick(now: Long) {
        val s = session ?: return
        when {
            continuous -> {
                s.lastActivityAt = now
                persist(s, now)
            }
            now - s.lastActivityAt > IDLE_CUTOFF_MS -> {
                close(s, s.lastActivityAt)
                session = null // the next page turn starts a new session
            }
            else -> persist(s, s.lastActivityAt)
        }
    }

    private fun startHeartbeat() {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                if (events.trySend(Event.Tick).isClosed) break
            }
        }
    }

    private suspend fun persist(s: ActiveSession, endAt: Long) {
        val duration = endAt - s.startedAt
        if (duration < MIN_SESSION_MS) return
        val row = ReadingSessionEntity(
            id = s.rowId ?: 0,
            bookId = (target as? SessionTarget.Ebook)?.bookId,
            audiobookId = (target as? SessionTarget.Audiobook)?.audiobookId,
            type = if (continuous) SessionType.AUDIOBOOK else SessionType.EBOOK,
            startedAt = s.startedAt,
            endedAt = endAt,
            pagesRead = if (continuous) null else s.pages,
            durationMs = duration,
        )
        val id = s.rowId
        if (id == null) s.rowId = dao.insert(row) else dao.update(row)
    }

    private suspend fun close(s: ActiveSession, endAt: Long) {
        if (endAt - s.startedAt >= MIN_SESSION_MS) {
            persist(s, endAt)
        } else {
            s.rowId?.let { dao.delete(it) }
        }
    }

    companion object {
        const val IDLE_CUTOFF_MS = 5 * 60_000L
        const val MIN_SESSION_MS = 10_000L
        const val HEARTBEAT_MS = 30_000L
    }
}

class ReadingSessionTrackerFactory @Inject constructor(
    private val dao: ReadingSessionDao,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    fun create(target: SessionTarget): ReadingSessionTracker =
        ReadingSessionTracker(target, dao, appScope, System::currentTimeMillis)
}
