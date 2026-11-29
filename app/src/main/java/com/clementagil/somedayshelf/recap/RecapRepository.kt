package com.clementagil.somedayshelf.recap

import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.core.di.IoDispatcher
import com.clementagil.somedayshelf.data.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Recaps are computed on demand from sessions (CLAUDE.md decision 16); nothing is snapshotted. */
@Singleton
class RecapRepository @Inject constructor(
    private val sessionDao: ReadingSessionDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val settings: SettingsRepository,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** Every completed week, month and year with data, most recent end first. */
    suspend fun history(): List<RecapPeriod> = withContext(io) {
        val days = sessionDays()
        val today = LocalDate.now(zone)
        RecapType.entries
            .flatMap { RecapCalculator.completedPeriods(it, days, today) }
            .sortedWith(compareByDescending<RecapPeriod> { it.range.endExclusive }.thenByDescending { it.type.ordinal })
    }

    suspend fun recap(period: RecapPeriod): Recap = withContext(io) {
        val range = period.range
        val sessions = sessionDao.getBetween(range.startMillis(zone), range.endMillis(zone))
        val previous = RecapCalculator.previous(period).range
        val previousTotal = sessionDao.getBetween(previous.startMillis(zone), previous.endMillis(zone)).sumOf { it.durationMs }
        val finished = bookDao.countFinishedBetween(range.startMillis(zone), range.endMillis(zone)) +
            audiobookDao.countFinishedBetween(range.startMillis(zone), range.endMillis(zone))
        RecapCalculator.compute(period, sessions, previousTotal, finished, zone)
    }

    /**
     * The recap to show automatically at launch: the period that just ended, if it has data and has not
     * been shown yet. Years first, then months, then weeks (a new year is also a new month and week).
     */
    suspend fun unseenRecap(): RecapPeriod? = withContext(io) {
        val days = sessionDays().toSet()
        val today = LocalDate.now(zone)
        RecapType.entries.reversed().firstNotNullOfOrNull { type ->
            val justEnded = RecapCalculator.previous(RecapCalculator.periodContaining(type, today))
            val hasData = days.any { it in justEnded.range }
            val seen = settings.lastSeenRecapStart(type.name)?.let { it >= justEnded.start.toEpochDay() } == true
            justEnded.takeIf { hasData && !seen }
        }
    }

    /**
     * Marks [period] (and every older period of the same type) as seen. Opening an older recap from
     * the history never moves the marker backwards.
     */
    suspend fun markSeenIfNewer(period: RecapPeriod) {
        val current = settings.lastSeenRecapStart(period.type.name) ?: Long.MIN_VALUE
        if (period.start.toEpochDay() > current) settings.setLastSeenRecapStart(period.type.name, period.start.toEpochDay())
    }

    private suspend fun sessionDays(): List<LocalDate> =
        sessionDao.allStartTimes().map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
}
