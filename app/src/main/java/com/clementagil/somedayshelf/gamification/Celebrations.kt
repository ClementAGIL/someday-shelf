package com.clementagil.somedayshelf.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A moment worth a full-screen celebration. */
sealed interface Celebration {
    data class BookFinished(val book: FinishedBook) : Celebration
    data class BadgeUnlocked(val badge: Badge) : Celebration
}

/** Queues celebrations from the gamification engine and shows them one at a time, in order. */
@HiltViewModel
class CelebrationsViewModel @Inject constructor(gamification: GamificationRepository) : ViewModel() {
    private val queue = MutableStateFlow<List<Celebration>>(emptyList())

    val current: StateFlow<Celebration?> = queue
        .map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            // A burst (e.g. several books marked finished at once) never turns into an endless show.
            gamification.celebrations.collect { c -> queue.update { if (it.size < MAX_QUEUED) it + c else it } }
        }
    }

    fun dismiss(celebration: Celebration) {
        queue.update { list -> if (list.firstOrNull() == celebration) list.drop(1) else list }
    }

    private companion object {
        const val MAX_QUEUED = 5
    }
}
