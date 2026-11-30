package com.clementagil.somedayshelf.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.clementagil.somedayshelf.MainActivity
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.phrases.PhrasePool
import com.clementagil.somedayshelf.phrases.RecapPhraseSelector
import com.clementagil.somedayshelf.ui.navigation.DeepLinks
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** Posts the daily reading reminder, then schedules the next one. */
@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val settingsRepository: SettingsRepository,
    private val scheduler: ReminderScheduler,
    private val sessionDao: ReadingSessionDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val phrases: RecapPhraseSelector,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        val now = ZonedDateTime.now()
        try {
            if (settings.reminderEnabled && shouldNotify(now, settings.reminderMinuteOfDay, settings.reminderDays, settings.reminderSmartSuppression)) {
                notifyNow()
            }
        } finally {
            // Always keep the chain alive, even if posting failed.
            scheduler.reschedule(settings, now.plusMinutes(1), fromRunningWorker = true)
        }
        return Result.success()
    }

    private suspend fun shouldNotify(
        now: ZonedDateTime,
        minuteOfDay: Int,
        days: Set<java.time.DayOfWeek>,
        smartSuppression: Boolean,
    ): Boolean {
        val scheduled = scheduledOccurrence(now, minuteOfDay)
        if (scheduled.dayOfWeek !in days) return false
        // WorkManager may run very late (phone off, Doze): a reminder hours after its time is noise.
        if (Duration.between(scheduled, now).abs() > MAX_LATENESS) return false
        if (smartSuppression) {
            // "Already read today" refers to the reminder's day, even when it is delivered after midnight.
            val startOfDay = scheduled.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()
            if (sessionDao.getBetween(startOfDay, Long.MAX_VALUE).isNotEmpty()) return false
        }
        return true
    }

    private suspend fun notifyNow() {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        // Mention what the user is currently reading or listening to, most recent first.
        val book = bookDao.mostRecentInProgress()
        val audiobook = audiobookDao.mostRecentInProgress()
        val bookIsMoreRecent = (book?.lastOpenedAt ?: Long.MIN_VALUE) >= (audiobook?.lastPlayedAt ?: Long.MIN_VALUE)
        val (title, intent) = when {
            book != null && bookIsMoreRecent -> book.title to DeepLinks.openBook(context, book.id, book.format.name)
            audiobook != null -> audiobook.title to DeepLinks.openAudiobook(context, audiobook.id)
            else -> null to Intent(context, MainActivity::class.java)
        }
        val text = if (title != null) phrases.pick(PhrasePool.REMINDER_IN_PROGRESS, title) else phrases.pick(PhrasePool.REMINDER_GENERIC)
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.reminder_channel_description) },
        )
    }

    companion object {
        const val UNIQUE_NAME = "daily_reminder"
        private const val CHANNEL_ID = "reading_reminder"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_CODE = 1001
        private val MAX_LATENESS: Duration = Duration.ofHours(2)
    }
}
