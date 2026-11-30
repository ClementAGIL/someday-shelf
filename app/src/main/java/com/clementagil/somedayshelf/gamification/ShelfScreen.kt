package com.clementagil.somedayshelf.gamification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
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
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.data.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ShelfViewModel @Inject constructor(
    gamification: GamificationRepository,
    library: LibraryRepository,
) : ViewModel() {

    /** Finished books and audiobooks in finishing order, sized by pages or listening hours. */
    val spines: StateFlow<List<Spine>> = combine(library.books, library.audiobooks) { books, audiobooks ->
        val ebookSpines = books.filter { it.status == ReadingStatus.FINISHED }.map { book ->
            Spine(
                key = "book-${book.id}",
                title = book.title,
                author = book.author,
                finishedAt = book.finishedAt ?: book.lastOpenedAt ?: book.dateAdded,
                thickness = book.totalPages?.let { ((it - 50) / 850f) } ?: UNKNOWN_THICKNESS,
            )
        }
        val audioSpines = audiobooks.filter { it.status == ReadingStatus.FINISHED }.map { audiobook ->
            Spine(
                key = "audio-${audiobook.id}",
                title = audiobook.title,
                author = audiobook.author,
                finishedAt = audiobook.finishedAt ?: audiobook.lastPlayedAt ?: audiobook.dateAdded,
                thickness = if (audiobook.totalDurationMs > 0) audiobook.totalDurationMs / MAX_AUDIO_MS else UNKNOWN_THICKNESS,
            )
        }
        (ebookSpines + audioSpines).sortedBy { it.finishedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val progress: StateFlow<UserProgressEntity?> =
        gamification.progress.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val unlockedBadges: StateFlow<Map<String, Long>> =
        gamification.unlockedBadges.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfDestination(viewModel: ShelfViewModel = hiltViewModel()) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val unlocked by viewModel.unlockedBadges.collectAsStateWithLifecycle()
    val spines by viewModel.spines.collectAsStateWithLifecycle()
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_shelf)) }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            progress?.let { ProfileHeader(it) }
            Text(stringResource(R.string.bookshelf_title, spines.size), style = MaterialTheme.typography.titleLarge)
            Bookshelf(spines)
            BadgeGrid(unlocked)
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
private fun BadgeGrid(unlocked: Map<String, Long>) {
    Text(
        stringResource(R.string.badges_title, unlocked.keys.count { Badge.byId(it) != null }, Badge.entries.size),
        style = MaterialTheme.typography.titleLarge,
    )
    // A plain grid inside the scrolling column (the catalogue is small and static).
    Badge.entries.chunked(BADGES_PER_ROW).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { badge -> BadgeTile(badge, unlocked.containsKey(badge.id), Modifier.weight(1f)) }
            repeat(BADGES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun BadgeTile(badge: Badge, isUnlocked: Boolean, modifier: Modifier) {
    val title = stringResource(badge.title)
    val description = stringResource(badge.description)
    val state = stringResource(if (isUnlocked) R.string.badge_unlocked else R.string.badge_locked)
    Column(
        modifier
            .alpha(if (isUnlocked) 1f else 0.4f)
            .clearAndSetSemantics { contentDescription = "$title. $description. $state" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = if (isUnlocked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(64.dp),
        ) {
            Icon(
                if (isUnlocked) badge.icon else Icons.Outlined.Lock,
                contentDescription = null,
                modifier = Modifier.padding(16.dp),
            )
        }
        Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private const val BADGES_PER_ROW = 3
private const val UNKNOWN_THICKNESS = 0.3f
private const val MAX_AUDIO_MS = 20f * 3_600_000f

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
    }
}
