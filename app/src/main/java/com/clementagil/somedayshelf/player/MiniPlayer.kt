package com.clementagil.somedayshelf.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.data.AudiobookRepository
import com.clementagil.somedayshelf.ui.components.BookCover
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class MiniPlayerState(val audiobook: AudiobookEntity, val playback: PlaybackSnapshot)

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val connection: PlayerConnection,
    repository: AudiobookRepository,
) : ViewModel() {
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<MiniPlayerState?> = connection.state
        .map { it.audiobookId }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observe(id)
        }
        .flatMapLatest { audiobook ->
            if (audiobook == null) flowOf(null) else connection.state.map { MiniPlayerState(audiobook, it) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun playPause() = connection.playPause()
}

/** Compact player shown above the bottom navigation while an audiobook is loaded. */
@Composable
fun MiniPlayer(onOpen: (audiobookId: Long) -> Unit, viewModel: MiniPlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // A book that is over (played to the end, or marked finished while paused) has nothing left to control.
    val current = state?.takeUnless { it.playback.isEnded || (it.audiobook.status == ReadingStatus.FINISHED && !it.playback.isPlaying) }
        ?: return
    val openLabel = stringResource(R.string.mini_player_open)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
        Column {
            val duration = current.playback.durationMs
            LinearProgressIndicator(
                progress = { if (duration > 0) (current.playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                drawStopIndicator = {},
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = openLabel) { onOpen(current.audiobook.id) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCover(current.audiobook.title, current.audiobook.coverPath, Modifier.size(44.dp).aspectRatio(1f))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(current.audiobook.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    current.audiobook.author?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = viewModel::playPause) {
                    Icon(
                        if (current.playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(if (current.playback.isPlaying) R.string.player_pause else R.string.player_play),
                    )
                }
            }
        }
    }
}
