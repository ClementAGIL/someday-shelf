package com.clementagil.somedayshelf.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.core.model.AppSettings
import com.clementagil.somedayshelf.core.model.ThemeMode
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.reminder.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import javax.inject.Inject

/** In-app language choices; null follows the phone's language. */
enum class AppLanguage(val tag: String?) { SYSTEM(null), ENGLISH("en"), FRENCH("fr") }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _language = MutableStateFlow(currentLanguage())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun setReminderEnabled(enabled: Boolean) = updateReminder { repository.setReminderEnabled(enabled) }

    fun setReminderTime(minuteOfDay: Int) = updateReminder { repository.setReminderMinuteOfDay(minuteOfDay) }

    fun toggleReminderDay(day: DayOfWeek) = updateReminder {
        val days = repository.settings.first().reminderDays
        repository.setReminderDays(if (day in days) days - day else days + day)
    }

    fun setSmartSuppression(enabled: Boolean) = updateReminder { repository.setReminderSmartSuppression(enabled) }

    /** Persists a reminder change, then re-aims the scheduled reminder at the new settings. */
    private fun updateReminder(change: suspend () -> Unit) {
        viewModelScope.launch {
            change()
            reminderScheduler.reschedule(repository.settings.first())
        }
    }

    fun setWeeklyGoal(minutes: Int?) {
        viewModelScope.launch { repository.setWeeklyGoalMinutes(minutes) }
    }

    fun setSmartRewind(enabled: Boolean) {
        viewModelScope.launch { repository.setSmartRewind(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    /**
     * AppCompat persists the choice itself (decision 4) and recreates the activity with the new
     * locale; the navigator restoration logic in MainActivity keeps an open reader working.
     */
    fun setLanguage(language: AppLanguage) {
        _language.value = language
        val locales = language.tag?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList()
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private fun currentLanguage(): AppLanguage {
        val tag = AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)?.language
        return AppLanguage.entries.firstOrNull { it.tag != null && it.tag == tag } ?: AppLanguage.SYSTEM
    }
}
