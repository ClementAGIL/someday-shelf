package com.clementagil.somedayshelf.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.clementagil.somedayshelf.core.model.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Next reminder strictly after [now], on one of [days] at [minuteOfDay] local time; null if no day
 * is enabled. Pure function (CLAUDE.md decision 5).
 */
fun nextReminderTime(now: ZonedDateTime, minuteOfDay: Int, days: Set<DayOfWeek>): ZonedDateTime? {
    if (days.isEmpty()) return null
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    for (offset in 0..7) {
        val date = now.toLocalDate().plusDays(offset.toLong())
        if (date.dayOfWeek !in days) continue
        // ZonedDateTime.of resolves DST gaps/overlaps to a valid instant.
        val candidate = ZonedDateTime.of(date, time, now.zone)
        if (candidate.isAfter(now)) return candidate
    }
    return null
}

/**
 * The reminder occurrence a run at [now] belongs to: today's or yesterday's [minuteOfDay], whichever is
 * closer, so a 23:30 reminder delivered at 00:10 still counts as the 23:30 one. Pure function.
 */
fun scheduledOccurrence(now: ZonedDateTime, minuteOfDay: Int): ZonedDateTime {
    val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    val today = now.toLocalDate()
    return listOf(today, today.minusDays(1))
        .map { ZonedDateTime.of(it, time, now.zone) }
        .minBy { Duration.between(it, now).abs() }
}

/** Keeps exactly one pending reminder job, aimed at the next enabled day/time. */
@Singleton
class ReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /**
     * @param fromRunningWorker true when the reminder worker re-arms itself. The next run is then
     * appended after the running one: replacing the unique work would cancel the worker that is
     * calling this. Settings changes keep replacing, which is what drops an outdated pending reminder.
     */
    fun reschedule(settings: AppSettings, now: ZonedDateTime = ZonedDateTime.now(), fromRunningWorker: Boolean = false) {
        val workManager = WorkManager.getInstance(context)
        val next = if (settings.reminderEnabled) {
            nextReminderTime(now, settings.reminderMinuteOfDay, settings.reminderDays)
        } else {
            null
        }
        if (next == null) {
            // From the worker there is nothing else pending: cancelling would only cancel itself.
            if (!fromRunningWorker) workManager.cancelUniqueWork(ReminderWorker.UNIQUE_NAME)
            return
        }
        val delayMs = Duration.between(now, next).toMillis().coerceAtLeast(0)
        workManager.enqueueUniqueWork(
            ReminderWorker.UNIQUE_NAME,
            if (fromRunningWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .addTag(ReminderWorker.UNIQUE_NAME)
                .build(),
        )
    }
}
