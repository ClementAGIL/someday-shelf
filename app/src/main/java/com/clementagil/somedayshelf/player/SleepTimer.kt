package com.clementagil.somedayshelf.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SleepTimerState {
    data object Off : SleepTimerState

    /** Pause when `SystemClock.elapsedRealtime()` reaches [endsAtElapsed] (immune to clock changes). */
    data class Timed(val endsAtElapsed: Long) : SleepTimerState {
        fun remainingMs(now: Long = SystemClock.elapsedRealtime()) = (endsAtElapsed - now).coerceAtLeast(0)
    }

    data object EndOfChapter : SleepTimerState
}

/**
 * Sleep timer shared in-process by the player UI (sets it) and [PlaybackService] (enforces it).
 * The UI and the service live in the same process, so no session command round-trip is needed.
 */
@Singleton
class SleepTimer @Inject constructor() {
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startMinutes(minutes: Int) {
        require(minutes > 0) { "minutes must be positive" }
        _state.value = SleepTimerState.Timed(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun startEndOfChapter() {
        _state.value = SleepTimerState.EndOfChapter
    }

    fun cancel() {
        _state.value = SleepTimerState.Off
    }

    companion object {
        val PRESET_MINUTES = listOf(15, 30, 45, 60)
    }
}
