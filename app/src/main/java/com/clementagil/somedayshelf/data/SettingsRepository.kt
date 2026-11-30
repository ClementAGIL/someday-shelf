package com.clementagil.somedayshelf.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clementagil.somedayshelf.core.model.AppSettings
import com.clementagil.somedayshelf.core.model.LibrarySort
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.core.model.LibraryViewMode
import com.clementagil.somedayshelf.core.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.DayOfWeek
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Typed access to user preferences. Key names are persisted on the device: never rename them
 * without a DataStore migration.
 */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore = context.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }
        .distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) = dataStore.edit { it[Keys.THEME_MODE] = mode.name }

    suspend fun setReminderEnabled(enabled: Boolean) = dataStore.edit { it[Keys.REMINDER_ENABLED] = enabled }

    suspend fun setReminderMinuteOfDay(minute: Int) {
        require(minute in 0 until MINUTES_PER_DAY) { "minute of day out of range: $minute" }
        dataStore.edit { it[Keys.REMINDER_MINUTE] = minute }
    }

    suspend fun setReminderDays(days: Set<DayOfWeek>) =
        dataStore.edit { prefs -> prefs[Keys.REMINDER_DAYS] = days.map { it.name }.toSet() }

    suspend fun setReminderSmartSuppression(enabled: Boolean) =
        dataStore.edit { it[Keys.REMINDER_SMART_SUPPRESSION] = enabled }

    suspend fun setWeeklyGoalMinutes(minutes: Int?) = dataStore.edit { prefs ->
        if (minutes == null || minutes <= 0) prefs.remove(Keys.WEEKLY_GOAL) else prefs[Keys.WEEKLY_GOAL] = minutes
    }

    suspend fun setSmartRewind(enabled: Boolean) = dataStore.edit { it[Keys.SMART_REWIND] = enabled }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) = dataStore.edit { it[Keys.LIBRARY_VIEW] = mode.name }

    suspend fun setLibrarySort(sort: LibrarySort) = dataStore.edit { it[Keys.LIBRARY_SORT] = sort.name }

    val readerSettings: Flow<ReaderSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            val defaults = ReaderSettings()
            ReaderSettings(
                fontScale = (prefs[Keys.READER_FONT_SCALE] ?: defaults.fontScale)
                    .coerceIn(ReaderSettings.MIN_FONT_SCALE, ReaderSettings.MAX_FONT_SCALE),
                font = enumOrDefault(prefs[Keys.READER_FONT], defaults.font),
                lineSpacing = prefs[Keys.READER_LINE_SPACING]?.takeIf { it in ReaderSettings.LINE_SPACINGS },
                margins = prefs[Keys.READER_MARGINS]?.takeIf { it in ReaderSettings.MARGINS } ?: defaults.margins,
                pageTheme = enumOrDefault(prefs[Keys.READER_PAGE_THEME], defaults.pageTheme),
                volumeKeysTurnPages = prefs[Keys.READER_VOLUME_KEYS] ?: defaults.volumeKeysTurnPages,
                brightness = prefs[Keys.READER_BRIGHTNESS]?.coerceIn(ReaderSettings.MIN_BRIGHTNESS, 1f),
            )
        }
        .distinctUntilChanged()

    suspend fun updateReaderSettings(settings: ReaderSettings) = dataStore.edit { prefs ->
        prefs[Keys.READER_FONT_SCALE] =
            settings.fontScale.coerceIn(ReaderSettings.MIN_FONT_SCALE, ReaderSettings.MAX_FONT_SCALE)
        prefs[Keys.READER_FONT] = settings.font.name
        if (settings.lineSpacing == null) prefs.remove(Keys.READER_LINE_SPACING) else prefs[Keys.READER_LINE_SPACING] = settings.lineSpacing
        prefs[Keys.READER_MARGINS] = settings.margins
        prefs[Keys.READER_PAGE_THEME] = settings.pageTheme.name
        prefs[Keys.READER_VOLUME_KEYS] = settings.volumeKeysTurnPages
        if (settings.brightness == null) {
            prefs.remove(Keys.READER_BRIGHTNESS)
        } else {
            prefs[Keys.READER_BRIGHTNESS] = settings.brightness.coerceIn(ReaderSettings.MIN_BRIGHTNESS, 1f)
        }
    }

    /** Start (epoch day) of the most recent recap of [type] already shown; recaps are auto-shown once. */
    suspend fun lastSeenRecapStart(type: String): Long? = dataStore.data.first()[longPreferencesKey("last_seen_recap_$type")]

    suspend fun setLastSeenRecapStart(type: String, epochDay: Long) =
        dataStore.edit { it[longPreferencesKey("last_seen_recap_$type")] = epochDay }

    /** Celebrations (finished books, badges) up to this time (epoch ms) were shown; null before the first launch with them. */
    suspend fun celebratedUntil(): Long? = dataStore.data.first()[Keys.CELEBRATED_UNTIL]

    /** Moves the mark forward only: celebrations shown out of order never make it go back. */
    suspend fun advanceCelebratedUntil(epochMs: Long) = dataStore.edit { prefs ->
        if (epochMs > (prefs[Keys.CELEBRATED_UNTIL] ?: Long.MIN_VALUE)) prefs[Keys.CELEBRATED_UNTIL] = epochMs
    }

    /** Version of the metadata extraction logic that produced the stored library metadata. */
    suspend fun getMetadataVersion(): Int = dataStore.data.first()[Keys.METADATA_VERSION] ?: 0

    suspend fun setMetadataVersion(version: Int) = dataStore.edit { it[Keys.METADATA_VERSION] = version }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = enumOrDefault(this[Keys.THEME_MODE], defaults.themeMode),
            reminderEnabled = this[Keys.REMINDER_ENABLED] ?: defaults.reminderEnabled,
            reminderMinuteOfDay = this[Keys.REMINDER_MINUTE]
                ?.takeIf { it in 0 until MINUTES_PER_DAY } ?: defaults.reminderMinuteOfDay,
            reminderDays = this[Keys.REMINDER_DAYS]
                ?.mapNotNull { name -> DayOfWeek.entries.firstOrNull { it.name == name } }
                ?.toSet() ?: defaults.reminderDays,
            reminderSmartSuppression = this[Keys.REMINDER_SMART_SUPPRESSION] ?: defaults.reminderSmartSuppression,
            weeklyGoalMinutes = this[Keys.WEEKLY_GOAL],
            smartRewind = this[Keys.SMART_REWIND] ?: defaults.smartRewind,
            libraryViewMode = enumOrDefault(this[Keys.LIBRARY_VIEW], defaults.libraryViewMode),
            librarySort = enumOrDefault(this[Keys.LIBRARY_SORT], defaults.librarySort),
        )
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute_of_day")
        val REMINDER_DAYS = stringSetPreferencesKey("reminder_days")
        val REMINDER_SMART_SUPPRESSION = booleanPreferencesKey("reminder_smart_suppression")
        val WEEKLY_GOAL = intPreferencesKey("weekly_goal_minutes")
        val SMART_REWIND = booleanPreferencesKey("smart_rewind")
        val LIBRARY_VIEW = stringPreferencesKey("library_view_mode")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val METADATA_VERSION = intPreferencesKey("metadata_version")
        val CELEBRATED_UNTIL = longPreferencesKey("celebrated_until")
        val READER_FONT_SCALE = floatPreferencesKey("reader_font_scale")
        val READER_FONT = stringPreferencesKey("reader_font")
        val READER_LINE_SPACING = floatPreferencesKey("reader_line_spacing")
        val READER_MARGINS = floatPreferencesKey("reader_margins")
        val READER_PAGE_THEME = stringPreferencesKey("reader_page_theme")
        val READER_VOLUME_KEYS = booleanPreferencesKey("reader_volume_keys")
        val READER_BRIGHTNESS = floatPreferencesKey("reader_brightness")
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}
