package com.clementagil.somedayshelf.gamification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.entity.UserProgressEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ShelfViewModel @Inject constructor(gamification: GamificationRepository) : ViewModel() {
    val progress: StateFlow<UserProgressEntity?> =
        gamification.progress.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfDestination(viewModel: ShelfViewModel = hiltViewModel()) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_shelf)) }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            progress?.let { ProfileHeader(it) }
        }
    }
}

/** Level, XP towards the next level, and the streak with its multiplier and freezes. */
@Composable
fun ProfileHeader(progress: UserProgressEntity) {
    val levelStart = GamificationEngine.xpForLevel(progress.currentLevel)
    val nextLevel = GamificationEngine.xpForLevel(progress.currentLevel + 1)
    val fraction = ((progress.totalXp - levelStart).toFloat() / (nextLevel - levelStart)).coerceIn(0f, 1f)

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.profile_level, progress.currentLevel), style = MaterialTheme.typography.headlineMedium)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp),
                drawStopIndicator = {},
            )
            Text(
                stringResource(R.string.profile_xp_to_next, progress.totalXp, nextLevel, progress.currentLevel + 1),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(
                    value = "🔥 ${progress.currentStreakDays}",
                    label = pluralStringResource(R.plurals.profile_streak_days, progress.currentStreakDays),
                )
                Stat(
                    value = String.format(LocalConfiguration.current.locales[0], "×%.1f", GamificationEngine.multiplierFor(progress.currentStreakDays)),
                    label = stringResource(R.string.profile_multiplier),
                )
                Stat(value = "❄️ ${progress.streakFreezes}", label = stringResource(R.string.profile_freezes))
                Stat(value = progress.longestStreak.toString(), label = stringResource(R.string.profile_longest))
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
    }
}
