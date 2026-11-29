package com.clementagil.somedayshelf.gamification

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject

/** Forwards badge unlock events to the app shell, which celebrates them with a snackbar. */
@HiltViewModel
class BadgeUnlocksViewModel @Inject constructor(gamification: GamificationRepository) : ViewModel() {
    val newBadges: SharedFlow<List<Badge>> = gamification.newBadges
}
