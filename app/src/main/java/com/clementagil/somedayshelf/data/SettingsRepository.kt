package com.clementagil.somedayshelf.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clementagil.somedayshelf.core.model.AppSettings
import com.clementagil.somedayshelf.core.model.LibrarySort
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

    suspend fun setLibraryViewMode(mode: LibraryViewMode) = dataStore.edit { it[Keys.LIBRARY_VIEW] = mode.name }

    suspend fun setLibrarySort(sort: LibrarySort) = dataStore.edit { it[Keys.LIBRARY_SORT] = sort.name }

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
        val LIBRARY_VIEW = stringPreferencesKey("library_view_mode")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val METADATA_VERSION = intPreferencesKey("metadata_version")
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}
