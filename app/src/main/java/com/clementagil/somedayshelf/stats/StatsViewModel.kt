package com.clementagil.somedayshelf.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.core.database.dao.ReadingSessionDao
import com.clementagil.somedayshelf.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.WEEK,
    /** 0 = current period, negative = past periods. */
    val offset: Int = 0,
    val summary: StatsSummary? = null,
    val canGoBack: Boolean = false,
    val weeklyGoalMinutes: Int? = null,
) {
    val canGoForward: Boolean get() = offset < 0 && period != StatsPeriod.ALL_TIME
}

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val sessionDao: ReadingSessionDao,
    settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val period = savedState.getStateFlow(KEY_PERIOD, StatsPeriod.WEEK.name)
    private val offset = savedState.getStateFlow(KEY_OFFSET, 0)

    private val weeklyGoal = settings.settings.map { it.weeklyGoalMinutes }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<StatsUiState> = combine(period, offset) { p, o -> StatsPeriod.valueOf(p) to o }
        .flatMapLatest { (p, o) ->
            flow {
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                val firstDay = sessionDao.firstSessionStart()?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                val range = StatsCalculator.rangeFor(p, o, today, firstDay)
                // Browsing back stops at the period containing the first session.
                val canGoBack = p != StatsPeriod.ALL_TIME && firstDay != null && firstDay.isBefore(range.start)
                emit(Triple(range, zone, canGoBack))
            }.flatMapLatest { (range, zone, canGoBack) ->
                combine(sessionDao.observeBetween(range.startMillis(zone), range.endMillis(zone)), weeklyGoal) { sessions, goal ->
                    StatsUiState(p, o, StatsCalculator.summarize(p, range, sessions, zone), canGoBack, goal)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun selectPeriod(newPeriod: StatsPeriod) {
        savedState[KEY_PERIOD] = newPeriod.name
        savedState[KEY_OFFSET] = 0
    }

    fun previous() {
        if (uiState.value.canGoBack) savedState[KEY_OFFSET] = offset.value - 1
    }

    fun next() {
        if (uiState.value.canGoForward) savedState[KEY_OFFSET] = offset.value + 1
    }

    private companion object {
        const val KEY_PERIOD = "period"
        const val KEY_OFFSET = "offset"
    }
}
