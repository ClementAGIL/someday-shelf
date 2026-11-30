package com.clementagil.somedayshelf.core.model

import java.time.DayOfWeek

enum class ThemeMode { LIGHT, DARK, SYSTEM }

enum class LibraryViewMode { GRID, LIST }

enum class LibrarySort { LAST_OPENED, TITLE, AUTHOR }

/**
 * User preferences persisted in DataStore. The app language is intentionally absent: it is owned by
 * AppCompat's per-app locale storage (see CLAUDE.md decision 4).
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reminderEnabled: Boolean = false,
    /** Minutes after local midnight, e.g. 19:30 = 1170. */
    val reminderMinuteOfDay: Int = DEFAULT_REMINDER_MINUTE,
    val reminderDays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    /** Skip the reminder on days the user already read or listened. */
    val reminderSmartSuppression: Boolean = true,
    val weeklyGoalMinutes: Int? = null,
    /** Audiobooks: replay a few seconds when resuming after a pause (see SmartRewind). */
    val smartRewind: Boolean = false,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID,
    val librarySort: LibrarySort = LibrarySort.LAST_OPENED,
) {
    companion object {
        const val DEFAULT_REMINDER_MINUTE = 20 * 60

        /** Weekly goal choices in minutes (null = no goal). */
        val WEEKLY_GOAL_PRESETS = listOf(30, 60, 120, 180, 300)
    }
}
