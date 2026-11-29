package com.clementagil.somedayshelf.recap

import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import com.clementagil.somedayshelf.stats.DateRange
import com.clementagil.somedayshelf.stats.StatsCalculator
import com.clementagil.somedayshelf.stats.StatsPeriod
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class RecapType(val statsPeriod: StatsPeriod) { WEEK(StatsPeriod.WEEK), MONTH(StatsPeriod.MONTH), YEAR(StatsPeriod.YEAR) }

/** Inferred from when and how long sessions happen (one tag per recap). */
enum class ReadingPersonality { BINGE_READER, NIGHT_OWL, EARLY_BIRD, WEEKEND_READER, STEADY_READER, EXPLORER }

/** A completed recap period, identified by its type and first day. */
data class RecapPeriod(val type: RecapType, val start: LocalDate) {
    val range: DateRange
        get() = when (type) {
            RecapType.WEEK -> DateRange(start, start.plusWeeks(1))
            RecapType.MONTH -> DateRange(start, start.plusMonths(1))
            RecapType.YEAR -> DateRange(start, start.plusYears(1))
        }
}

data class Recap(
    val period: RecapPeriod,
    val totalMs: Long,
    val readingMs: Long,
    val listeningMs: Long,
    val pagesRead: Int,
    val booksFinished: Int,
    val longestStreakDays: Int,
    val personality: ReadingPersonality,
    /** Time compared with the fun baseline (CLAUDE.md decision 14): 1.0 = an "average reader". */
    val comparisonRatio: Double,
    /** Nothing was read in the previous period of the same type. */
    val isComeback: Boolean,
    val bars: List<com.clementagil.somedayshelf.stats.StatsBar>,
)

object RecapCalculator {
    /** Self-defined, clearly-labelled baseline; not a statistic (CLAUDE.md decision 14). */
    const val AVERAGE_READER_MINUTES_PER_DAY = 20
    /** A day counts towards a streak with at least this much reading or listening (decision 13). */
    const val STREAK_DAY_MIN_MS = 5 * 60_000L

    /** The period of [type] that contains [date]. */
    fun periodContaining(type: RecapType, date: LocalDate): RecapPeriod = RecapPeriod(
        type,
        when (type) {
            RecapType.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            RecapType.MONTH -> date.withDayOfMonth(1)
            RecapType.YEAR -> date.withDayOfYear(1)
        },
    )

    fun previous(period: RecapPeriod): RecapPeriod = RecapPeriod(
        period.type,
        when (period.type) {
            RecapType.WEEK -> period.start.minusWeeks(1)
            RecapType.MONTH -> period.start.minusMonths(1)
            RecapType.YEAR -> period.start.minusYears(1)
        },
    )

    /** Completed periods (strictly before the one containing [today]) that have at least one session. */
    fun completedPeriods(type: RecapType, sessionDays: Collection<LocalDate>, today: LocalDate): List<RecapPeriod> {
        val current = periodContaining(type, today)
        return sessionDays.map { periodContaining(type, it) }
            .filter { it.start.isBefore(current.start) }
            .distinct()
            .sortedByDescending { it.start }
    }

    fun compute(
        period: RecapPeriod,
        sessions: List<ReadingSessionEntity>,
        previousPeriodTotalMs: Long,
        booksFinished: Int,
        zone: ZoneId,
    ): Recap {
        val summary = StatsCalculator.summarize(period.type.statsPeriod, period.range, sessions, zone)
        val inPeriod = sessions.filter { localDate(it, zone) in period.range }
        val days = ChronoUnit.DAYS.between(period.range.start, period.range.endExclusive).coerceAtLeast(1)
        return Recap(
            period = period,
            totalMs = summary.totalMs,
            readingMs = summary.readingMs,
            listeningMs = summary.listeningMs,
            pagesRead = summary.pagesRead,
            booksFinished = booksFinished,
            longestStreakDays = longestStreak(inPeriod, zone),
            personality = personality(inPeriod, days, zone),
            comparisonRatio = summary.totalMs / (AVERAGE_READER_MINUTES_PER_DAY * 60_000.0 * days),
            isComeback = previousPeriodTotalMs == 0L && summary.totalMs > 0,
            bars = summary.bars,
        )
    }

    /** Longest run of consecutive days with at least [STREAK_DAY_MIN_MS] inside the sessions given. */
    fun longestStreak(sessions: List<ReadingSessionEntity>, zone: ZoneId): Int {
        val activeDays = sessions.groupBy { localDate(it, zone) }
            .filterValues { day -> day.sumOf { it.durationMs } >= STREAK_DAY_MIN_MS }
            .keys.sorted()
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in activeDays) {
            run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        return best
    }

    fun personality(sessions: List<ReadingSessionEntity>, daysInPeriod: Long, zone: ZoneId): ReadingPersonality {
        val total = sessions.sumOf { it.durationMs }
        if (total == 0L) return ReadingPersonality.EXPLORER
        fun shareOf(predicate: (ReadingSessionEntity) -> Boolean) =
            sessions.filter(predicate).sumOf { it.durationMs }.toDouble() / total
        val hourOf = { s: ReadingSessionEntity -> Instant.ofEpochMilli(s.startedAt).atZone(zone).hour }
        val activeDays = sessions.map { localDate(it, zone) }.distinct().size
        return when {
            total / sessions.size >= BINGE_SESSION_MS -> ReadingPersonality.BINGE_READER
            shareOf { hourOf(it) >= 21 || hourOf(it) < 5 } >= 0.5 -> ReadingPersonality.NIGHT_OWL
            shareOf { hourOf(it) in 5..8 } >= 0.5 -> ReadingPersonality.EARLY_BIRD
            shareOf { localDate(it, zone).dayOfWeek in WEEKEND } >= 0.6 -> ReadingPersonality.WEEKEND_READER
            activeDays >= daysInPeriod * 0.7 -> ReadingPersonality.STEADY_READER
            else -> ReadingPersonality.EXPLORER
        }
    }

    private fun localDate(session: ReadingSessionEntity, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(session.startedAt).atZone(zone).toLocalDate()

    private const val BINGE_SESSION_MS = 45 * 60_000L
    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
}
