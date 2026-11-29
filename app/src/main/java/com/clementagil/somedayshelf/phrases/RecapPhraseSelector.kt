package com.clementagil.somedayshelf.phrases

import android.content.Context
import androidx.annotation.ArrayRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clementagil.somedayshelf.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Message pools (string arrays, translated). Templates use positional placeholders (`%1$s`, `%2$d`…)
 * documented per pool; callers must pass matching arguments.
 */
enum class PhrasePool(@param:ArrayRes val arrayRes: Int, val key: String) {
    /** Daily reminder, nothing in progress. No placeholders. */
    REMINDER_GENERIC(R.array.phrases_reminder_generic, "reminder_generic"),

    /** Daily reminder about a book in progress. %1$s = title. */
    REMINDER_IN_PROGRESS(R.array.phrases_reminder_in_progress, "reminder_in_progress"),

    /** More than the fun baseline. %1$s = ratio, e.g. "3×". */
    RECAP_COMPARISON_MORE(R.array.phrases_recap_comparison_more, "recap_comparison_more"),

    /** Less than the fun baseline. %1$d = percentage of it. */
    RECAP_COMPARISON_LESS(R.array.phrases_recap_comparison_less, "recap_comparison_less"),

    /** Longest streak of 2+ days. %1$d = days. */
    RECAP_STREAK(R.array.phrases_recap_streak, "recap_streak"),

    /** No streak of 2+ days. No placeholders. */
    RECAP_NO_STREAK(R.array.phrases_recap_no_streak, "recap_no_streak"),

    /** Nothing in the previous period, something in this one. No placeholders. */
    RECAP_COMEBACK(R.array.phrases_recap_comeback, "recap_comeback"),

    /** Last slide. No placeholders. */
    RECAP_CLOSING(R.array.phrases_recap_closing, "recap_closing"),
}

/** Pure selection rule: uniform random choice among the indices not used recently. */
object PhraseSelection {
    const val HISTORY_SIZE = 3

    fun choose(poolSize: Int, recent: List<Int>, random: Random): Int {
        require(poolSize > 0) { "empty phrase pool" }
        // Never exclude the whole pool: keep at least one candidate.
        val excluded = recent.filter { it in 0 until poolSize }.take((poolSize - 1).coerceAtMost(HISTORY_SIZE)).toSet()
        val candidates = (0 until poolSize).filter { it !in excluded }
        return candidates[random.nextInt(candidates.size)]
    }

    fun updatedHistory(recent: List<Int>, chosen: Int): List<Int> = (listOf(chosen) + recent).distinct().take(HISTORY_SIZE)
}

private val Context.phraseHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "phrase_history")

/**
 * Picks varied messages for notifications and recaps: random within a pool, excluding the last
 * [PhraseSelection.HISTORY_SIZE] phrases used from that pool (history persisted per pool).
 */
@Singleton
class RecapPhraseSelector @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val store = context.phraseHistoryStore

    /** Picks a phrase from [pool] and formats it with [args], in the app's current language. */
    suspend fun pick(pool: PhrasePool, vararg args: Any, random: Random = Random.Default): String {
        val templates = context.resources.getStringArray(pool.arrayRes)
        val key = stringPreferencesKey(pool.key)
        var chosen = 0
        store.edit { prefs ->
            val recent = prefs[key]?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty()
            chosen = PhraseSelection.choose(templates.size, recent, random)
            prefs[key] = PhraseSelection.updatedHistory(recent, chosen).joinToString(",")
        }
        val locale: Locale = context.resources.configuration.locales[0]
        return if (args.isEmpty()) templates[chosen] else String.format(locale, templates[chosen], *args)
    }
}
