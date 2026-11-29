package com.clementagil.somedayshelf.stats

import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import com.clementagil.somedayshelf.core.model.SessionType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class StatsPeriod { WEEK, MONTH, YEAR, ALL_TIME }

/** A date range [start, endExclusive) in local dates. */
data class DateRange(val start: LocalDate, val endExclusive: LocalDate) {
    fun startMillis(zone: ZoneId) = start.atStartOfDay(zone).toInstant().toEpochMilli()
    fun endMillis(zone: ZoneId) = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
    operator fun contains(date: LocalDate) = !date.isBefore(start) && date.isBefore(endExclusive)
}

/** One bar of the chart. [range] is what the bar covers (one day, part of a week, a month or a year). */
data class StatsBar(val range: DateRange, val readingMs: Long, val listeningMs: Long) {
    val totalMs: Long get() = readingMs + listeningMs
}

data class StatsSummary(
    val range: DateRange,
    val readingMs: Long,
    val listeningMs: Long,
    val pagesRead: Int,
    val bars: List<StatsBar>,
) {
    /** Reading + listening: the honest headline, since pages and minutes don't compare across formats. */
    val totalMs: Long get() = readingMs + listeningMs
}

/**
 * Period aggregates computed from reading sessions only (never from book progress). A session counts
 * for the local day it started on (CLAUDE.md decisions 10 and 12: Monday-first weeks).
 */
object StatsCalculator {

    /** The range of [period] shifted by [offset] periods from the one containing [today] (offset ≤ 0). */
    fun rangeFor(period: StatsPeriod, offset: Int, today: LocalDate, firstSessionDay: LocalDate?): DateRange = when (period) {
        StatsPeriod.WEEK -> {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(offset.toLong())
            DateRange(monday, monday.plusWeeks(1))
        }
        StatsPeriod.MONTH -> {
            val month = YearMonth.from(today).plusMonths(offset.toLong())
            DateRange(month.atDay(1), month.plusMonths(1).atDay(1))
        }
        StatsPeriod.YEAR -> {
            val year = today.year + offset
            DateRange(LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1))
        }
        StatsPeriod.ALL_TIME -> {
            val firstYear = (firstSessionDay ?: today).year
            DateRange(LocalDate.of(firstYear, 1, 1), LocalDate.of(today.year + 1, 1, 1))
        }
    }

    fun summarize(
        period: StatsPeriod,
        range: DateRange,
        sessions: List<ReadingSessionEntity>,
        zone: ZoneId,
    ): StatsSummary {
        val dated = sessions
            .map { it to Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            .filter { (_, date) -> date in range }
        val bars = bucketsFor(period, range).map { bucket ->
            val inBucket = dated.filter { (_, date) -> date in bucket }.map { it.first }
            StatsBar(bucket, inBucket.readingMs(), inBucket.listeningMs())
        }
        val all = dated.map { it.first }
        return StatsSummary(
            range = range,
            readingMs = all.readingMs(),
            listeningMs = all.listeningMs(),
            pagesRead = all.sumOf { it.pagesRead ?: 0 },
            bars = bars,
        )
    }

    /** Days of a week; Monday-first weeks clipped to a month; months of a year; years of all time. */
    private fun bucketsFor(period: StatsPeriod, range: DateRange): List<DateRange> = when (period) {
        StatsPeriod.WEEK -> generateSequence(range.start) { it.plusDays(1) }
            .takeWhile { it.isBefore(range.endExclusive) }
            .map { DateRange(it, it.plusDays(1)) }
            .toList()
        StatsPeriod.MONTH -> buildList {
            var start = range.start
            while (start.isBefore(range.endExclusive)) {
                val nextMonday = start.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                val end = minOf(nextMonday, range.endExclusive)
                add(DateRange(start, end))
                start = end
            }
        }
        StatsPeriod.YEAR -> (0 until 12).map { m ->
            val first = range.start.plusMonths(m.toLong())
            DateRange(first, first.plusMonths(1))
        }
        StatsPeriod.ALL_TIME -> generateSequence(range.start) { it.plusYears(1) }
            .takeWhile { it.isBefore(range.endExclusive) }
            .map { DateRange(it, it.plusYears(1)) }
            .toList()
    }

    private fun List<ReadingSessionEntity>.readingMs() = filter { it.type == SessionType.EBOOK }.sumOf { it.durationMs }

    private fun List<ReadingSessionEntity>.listeningMs() = filter { it.type == SessionType.AUDIOBOOK }.sumOf { it.durationMs }
}
