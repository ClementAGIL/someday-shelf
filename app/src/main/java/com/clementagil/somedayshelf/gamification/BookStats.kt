package com.clementagil.somedayshelf.gamification

import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** The story of one finished book, from its reading or listening sessions. */
data class BookStats(
    val sessions: Int,
    val totalMs: Long,
    val longestSessionMs: Long,
    val pagesRead: Int,
    /** Distinct days with at least one session. */
    val activeDays: Int,
    /** First open or first session, whichever came first; null if unknown. */
    val startedAt: Long?,
    val finishedAt: Long?,
    /** Calendar days from start to finish, both included; null if either end is unknown. */
    val spanDays: Int?,
) {
    val averageSessionMs: Long get() = if (sessions > 0) totalMs / sessions else 0L

    /** Ebooks only, and only with enough data to mean something (a page turned, a minute read). */
    val pagesPerHour: Int?
        get() = if (pagesRead > 0 && totalMs >= MIN_MS_FOR_SPEED) (pagesRead * 3_600_000.0 / totalMs).roundToInt() else null

    private companion object {
        const val MIN_MS_FOR_SPEED = 60_000L
    }
}

object BookStatsCalculator {
    fun compute(sessions: List<ReadingSessionEntity>, firstOpenedAt: Long?, finishedAt: Long?, zone: ZoneId): BookStats {
        val day = { ms: Long -> Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() }
        val startedAt = listOfNotNull(firstOpenedAt, sessions.minOfOrNull { it.startedAt }).minOrNull()
        val span = if (startedAt != null && finishedAt != null && finishedAt >= startedAt) {
            ChronoUnit.DAYS.between(day(startedAt), day(finishedAt)).toInt() + 1
        } else {
            null
        }
        return BookStats(
            sessions = sessions.size,
            totalMs = sessions.sumOf { it.durationMs },
            longestSessionMs = sessions.maxOfOrNull { it.durationMs } ?: 0L,
            pagesRead = sessions.sumOf { it.pagesRead ?: 0 },
            activeDays = sessions.map { day(it.startedAt) }.distinct().size,
            startedAt = startedAt,
            finishedAt = finishedAt,
            spanDays = span,
        )
    }
}
