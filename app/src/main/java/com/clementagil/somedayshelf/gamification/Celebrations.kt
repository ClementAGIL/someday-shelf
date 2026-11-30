package com.clementagil.somedayshelf.gamification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A moment worth a full-screen celebration. */
sealed interface Celebration {
    /** When it happened (epoch ms): the "celebrated until" mark moves past it once shown. */
    val at: Long

    data class BookFinished(val book: FinishedBook) : Celebration {
        override val at: Long get() = book.finishedAt
    }

    data class BadgeUnlocked(val badge: Badge, val unlockedAt: Long) : Celebration {
        override val at: Long get() = unlockedAt
    }
}

/** What happened while no screen could celebrate it (app closed): summed up in one short message. */
data class AwayNews(val books: List<FinishedBook>, val badges: List<Celebration.BadgeUnlocked>) {
    val isEmpty: Boolean get() = books.isEmpty() && badges.isEmpty()
    val latestAt: Long get() = (books.map { it.finishedAt } + badges.map { it.unlockedAt }).maxOrNull() ?: 0L
}

/**
 * Queues celebrations from the gamification engine and shows them one at a time, in order. A
 * persisted "celebrated until" mark catches what happened while the app was closed: those get a
 * short message instead of the full show.
 */
@HiltViewModel
class CelebrationsViewModel @Inject constructor(
    private val gamification: GamificationRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val queue = MutableStateFlow<List<Celebration>>(emptyList())

    val current: StateFlow<Celebration?> = queue
        .map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _awayNews = MutableStateFlow<AwayNews?>(null)
    val awayNews: StateFlow<AwayNews?> = _awayNews.asStateFlow()

    init {
        viewModelScope.launch {
            // A burst (e.g. several books marked finished at once) never turns into an endless show.
            gamification.celebrations.collect { c -> queue.update { if (it.size < MAX_QUEUED) it + c else it } }
        }
        viewModelScope.launch { checkAwayNews() }
    }

    private suspend fun checkAwayNews() {
        val since = settings.celebratedUntil()
        if (since == null) {
            // First run with this feature: nothing from before counts as missed.
            settings.advanceCelebratedUntil(System.currentTimeMillis())
            return
        }
        val queued = queue.value
        val found = gamification.happenedSince(since)
        val news = AwayNews(
            books = found.books.filter { book -> queued.none { it is Celebration.BookFinished && it.book.key == book.key } },
            badges = found.badges.filter { badge -> queued.none { it is Celebration.BadgeUnlocked && it.badge == badge.badge } },
        )
        if (!news.isEmpty) _awayNews.value = news
    }

    fun dismiss(celebration: Celebration) {
        queue.update { list -> if (list.firstOrNull() == celebration) list.drop(1) else list }
        viewModelScope.launch { settings.advanceCelebratedUntil(celebration.at) }
    }

    /** The message is on screen: it won't be shown again. */
    fun awayNewsShown() {
        val news = _awayNews.value ?: return
        _awayNews.value = null
        viewModelScope.launch { settings.advanceCelebratedUntil(news.latestAt) }
    }

    private companion object {
        const val MAX_QUEUED = 5
    }
}
