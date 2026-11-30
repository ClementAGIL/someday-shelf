package com.clementagil.somedayshelf.recap

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.phrases.PhrasePool
import com.clementagil.somedayshelf.phrases.RecapPhraseSelector
import com.clementagil.somedayshelf.ui.navigation.RecapRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/** Phrases are picked once per screen so they don't change on recomposition. */
data class RecapContent(
    val recap: Recap,
    val comparison: String,
    val streak: String,
    val comeback: String?,
    val closing: String,
    /** Weekly recaps only, when a goal is set: share of the goal reached (may exceed 100). */
    val goalPercent: Int? = null,
)

@HiltViewModel
class RecapViewModel @Inject constructor(
    savedState: SavedStateHandle,
    repository: RecapRepository,
    phrases: RecapPhraseSelector,
    settings: SettingsRepository,
) : ViewModel() {
    private val route = savedState.toRoute<RecapRoute>()
    private val _content = MutableStateFlow<RecapContent?>(null)
    val content: StateFlow<RecapContent?> = _content.asStateFlow()

    init {
        viewModelScope.launch {
            val period = RecapPeriod(RecapType.valueOf(route.type), LocalDate.ofEpochDay(route.startEpochDay))
            val recap = repository.recap(period)
            repository.markSeenIfNewer(period)
            _content.value = RecapContent(
                recap = recap,
                comparison = if (recap.comparisonRatio >= 1.0) {
                    phrases.pick(PhrasePool.RECAP_COMPARISON_MORE, formatRatio(recap.comparisonRatio))
                } else {
                    phrases.pick(PhrasePool.RECAP_COMPARISON_LESS, (recap.comparisonRatio * 100).roundToInt())
                },
                streak = if (recap.longestStreakDays >= 2) {
                    phrases.pick(PhrasePool.RECAP_STREAK, recap.longestStreakDays)
                } else {
                    phrases.pick(PhrasePool.RECAP_NO_STREAK)
                },
                comeback = if (recap.isComeback) phrases.pick(PhrasePool.RECAP_COMEBACK) else null,
                closing = phrases.pick(PhrasePool.RECAP_CLOSING),
                goalPercent = settings.settings.first().weeklyGoalMinutes
                    ?.takeIf { period.type == RecapType.WEEK && it > 0 }
                    ?.let { goal -> (recap.totalMs * 100 / (goal * 60_000L)).toInt() },
            )
        }
    }

    private fun formatRatio(ratio: Double): String =
        if (ratio >= 10) "${ratio.roundToInt()}×" else String.format(Locale.getDefault(), "%.1f×", ratio)
}

@HiltViewModel
class RecapHistoryViewModel @Inject constructor(repository: RecapRepository) : ViewModel() {
    private val _periods = MutableStateFlow<List<RecapPeriod>?>(null)
    val periods: StateFlow<List<RecapPeriod>?> = _periods.asStateFlow()

    init {
        viewModelScope.launch { _periods.value = repository.history() }
    }
}

/** Finds, once per process start, the recap of a period that just ended and was not shown yet. */
@HiltViewModel
class RecapPromptViewModel @Inject constructor(private val repository: RecapRepository) : ViewModel() {
    private val _pending = MutableStateFlow<RecapPeriod?>(null)
    val pending: StateFlow<RecapPeriod?> = _pending.asStateFlow()

    init {
        viewModelScope.launch { _pending.value = repository.unseenRecap() }
    }

    fun consumed() {
        _pending.value = null
    }
}
