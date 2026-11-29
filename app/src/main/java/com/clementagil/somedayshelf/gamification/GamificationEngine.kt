package com.clementagil.somedayshelf.gamification

import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

data class GamificationState(
    val totalXp: Long,
    val level: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val lastReadDay: LocalDate?,
    val streakFreezes: Int,
    /** XP earned per session id (only sessions that exist). */
    val sessionXp: Map<Long, Int>,
) {
    /** Multiplier applied to reading done today (CLAUDE.md decision 13). */
    val currentMultiplier: Double get() = GamificationEngine.multiplierFor(currentStreakDays)
}

/**
 * Pure, deterministic gamification rules (CLAUDE.md decision 13). The whole state is recomputed from
 * the session history, which makes "backfill from history" trivial and keeps the state self-healing.
 */
object GamificationEngine {
    const val STREAK_DAY_MIN_MS = 5 * 60_000L
    const val FREEZE_EVERY_DAYS = 7
    const val MAX_FREEZES = 2
    const val MULTIPLIER_STEP = 0.1
    const val MAX_MULTIPLIER = 2.0
    const val FINISHED_BOOK_BONUS_XP = 50

    fun multiplierFor(streakDays: Int): Double = (1.0 + MULTIPLIER_STEP * streakDays).coerceAtMost(MAX_MULTIPLIER)

    /** Cumulative XP at which [level] starts: 0, 100, 300, 600… (level n ends at 50·n·(n+1)). */
    fun xpForLevel(level: Int): Long = 50L * (level - 1) * level

    fun levelFor(xp: Long): Int {
        var level = 1
        while (xp >= xpForLevel(level + 1)) level++
        return level
    }

    fun compute(
        sessions: List<ReadingSessionEntity>,
        finishedBooks: Int,
        today: LocalDate,
        zone: ZoneId,
    ): GamificationState {
        val byDay = sessions.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }.toSortedMap()
        val sessionXp = HashMap<Long, Int>(sessions.size)

        var streak = 0
        var longest = 0
        var freezes = 0
        var lastQualifying: LocalDate? = null

        for ((day, daySessions) in byDay) {
            // The streak carried into this day (after spending freezes on the days missed since the last one).
            val carried = carriedStreak(streak, freezes, lastQualifying, day)
            streak = carried.first
            freezes = carried.second

            val multiplier = multiplierFor(streak)
            daySessions.forEach { s -> sessionXp[s.id] = floor(s.durationMs / 60_000.0 * multiplier).toInt() }

            if (daySessions.sumOf { it.durationMs } >= STREAK_DAY_MIN_MS) {
                streak += 1
                if (streak % FREEZE_EVERY_DAYS == 0) freezes = (freezes + 1).coerceAtMost(MAX_FREEZES)
                longest = maxOf(longest, streak)
                lastQualifying = day
            }
        }

        // Is the streak still alive today? Today itself is not over, so it never breaks it.
        val (current, freezesLeft) = carriedStreak(streak, freezes, lastQualifying, today)
        val totalXp = sessionXp.values.sumOf { it.toLong() } + finishedBooks.toLong() * FINISHED_BOOK_BONUS_XP
        return GamificationState(
            totalXp = totalXp,
            level = levelFor(totalXp),
            currentStreakDays = current,
            longestStreakDays = longest,
            lastReadDay = lastQualifying,
            streakFreezes = freezesLeft,
            sessionXp = sessionXp,
        )
    }

    /**
     * Streak and freezes on [day], given the last qualifying day: consecutive days keep the streak,
     * each missed day in between consumes a freeze, and running out of freezes resets it to 0.
     */
    private fun carriedStreak(streak: Int, freezes: Int, lastQualifying: LocalDate?, day: LocalDate): Pair<Int, Int> {
        if (lastQualifying == null) return 0 to freezes
        val missed = ChronoUnit.DAYS.between(lastQualifying, day) - 1
        return when {
            missed <= 0 -> streak to freezes
            missed <= freezes -> streak to (freezes - missed.toInt())
            else -> 0 to 0
        }
    }
}
