package com.clementagil.somedayshelf.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.util.formatClock
import com.clementagil.somedayshelf.reader.common.ReaderError
import com.clementagil.somedayshelf.reader.common.ReaderLoading
import com.clementagil.somedayshelf.ui.components.BookCover
import kotlinx.coroutines.delay
import java.util.Locale

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

@Composable
fun PlayerDestination(onBack: () -> Unit, viewModel: PlayerViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    when {
        !state.isLoaded -> ReaderLoading()
        state.isUnavailable -> ReaderError(R.string.player_error_unavailable, onBack)
        else -> PlayerScreen(state, sleepTimer, viewModel, onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(state: PlayerUiState, sleepTimer: SleepTimerState, viewModel: PlayerViewModel, onBack: () -> Unit) {
    val audiobook = state.audiobook ?: return
    val playback = state.playback
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    val track = state.tracks.getOrNull(playback.trackIndex)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BookCover(audiobook.title, audiobook.coverPath, Modifier.widthIn(max = 280.dp).fillMaxWidth(0.7f).aspectRatio(1f))
            Spacer(Modifier.height(24.dp))
            Text(audiobook.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            audiobook.author?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(
                track?.chapterTitle ?: stringResource(R.string.player_chapter_number, playback.trackIndex + 1),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp),
            )

            Spacer(Modifier.weight(1f))
            PositionSlider(playback, onSeek = viewModel::seekTo)
            Text(
                stringResource(R.string.player_time_left, formatClock(state.totalMs - state.listenedMs)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = viewModel::previousTrack, enabled = state.isCurrent) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous_chapter)) }
                IconButton(onClick = viewModel::seekBack, enabled = state.isCurrent) { Icon(Icons.Filled.Replay30, stringResource(R.string.player_back_30)) }
                FilledIconButton(
                    onClick = viewModel::playPause,
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(),
                ) {
                    Icon(
                        if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(if (playback.isPlaying) R.string.player_pause else R.string.player_play),
                        modifier = Modifier.size(40.dp),
                    )
                }
                IconButton(onClick = viewModel::seekForward, enabled = state.isCurrent) { Icon(Icons.Filled.Forward30, stringResource(R.string.player_forward_30)) }
                IconButton(onClick = viewModel::nextTrack, enabled = state.isCurrent) { Icon(Icons.Filled.SkipNext, stringResource(R.string.player_next_chapter)) }
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = { showSpeed = true },
                    enabled = state.isCurrent,
                    label = { Text(formatSpeed(playback.speed)) },
                    leadingIcon = { Icon(Icons.Outlined.Speed, contentDescription = stringResource(R.string.player_speed)) },
                )
                AssistChip(
                    onClick = { showSleep = true },
                    label = { Text(sleepTimerLabel(sleepTimer)) },
                    leadingIcon = { Icon(Icons.Outlined.Bedtime, contentDescription = stringResource(R.string.player_sleep_timer)) },
                )
                AssistChip(
                    onClick = { showChapters = true },
                    label = { Text(stringResource(R.string.player_chapters)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.List, contentDescription = null) },
                )
            }
        }
    }

    if (showSleep) {
        SleepTimerSheet(
            active = sleepTimer != SleepTimerState.Off,
            onMinutes = {
                viewModel.startSleepTimer(it)
                showSleep = false
            },
            onEndOfChapter = {
                viewModel.sleepAtEndOfChapter()
                showSleep = false
            },
            onCancel = {
                viewModel.cancelSleepTimer()
                showSleep = false
            },
            onDismiss = { showSleep = false },
        )
    }
    if (showSpeed) SpeedSheet(playback.speed, onSelect = viewModel::setSpeed, onDismiss = { showSpeed = false })
    if (showChapters) {
        ChaptersSheet(
            state = state,
            onSelect = {
                viewModel.selectTrack(it)
                showChapters = false
            },
            onDismiss = { showChapters = false },
        )
    }
}

@Composable
private fun PositionSlider(playback: PlaybackSnapshot, onSeek: (Long) -> Unit) {
    // While dragging, show the thumb where the finger is instead of the polled position.
    var dragging by remember { mutableStateOf(false) }
    val sliderState = remember { SliderState(0f) }
    val duration = playback.durationMs.coerceAtLeast(1)
    if (!dragging) sliderState.value = (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val value = sliderState.value
    Column(Modifier.fillMaxWidth()) {
        Slider(
            state = sliderState,
            onValueChange = {
                dragging = true
                sliderState.value = it
            },
            onValueChangeFinished = {
                onSeek((sliderState.value * duration).toLong())
                dragging = false
            },
            enabled = playback.durationMs > 0,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatClock((value * duration).toLong()), style = MaterialTheme.typography.labelMedium)
            Text("-" + formatClock(duration - (value * duration).toLong()), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(current: Float, onSelect: (Float) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(stringResource(R.string.player_speed), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SPEEDS.forEach { speed ->
                    FilterChip(
                        selected = kotlin.math.abs(speed - current) < 0.01f,
                        onClick = { onSelect(speed) },
                        label = { Text(formatSpeed(speed)) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChaptersSheet(state: PlayerUiState, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (state.playback.trackIndex - 2).coerceAtLeast(0))
        LazyColumn(state = listState, modifier = Modifier.padding(bottom = 24.dp)) {
            itemsIndexed(state.tracks, key = { _, t -> t.id }) { index, track ->
                val current = index == state.playback.trackIndex
                ListItem(
                    supportingContent = { Text(formatClock(track.durationMs)) },
                    leadingContent = {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                            Text("${index + 1}", style = MaterialTheme.typography.labelLarge)
                        }
                    },
                    modifier = Modifier.clickable { onSelect(index) },
                ) {
                    Text(
                        track.chapterTitle ?: stringResource(R.string.player_chapter_number, index + 1),
                        fontWeight = if (current) FontWeight.Bold else null,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** "Sleep", "End of chapter", or the remaining time ticking every second. */
@Composable
private fun sleepTimerLabel(state: SleepTimerState): String = when (state) {
    SleepTimerState.Off -> stringResource(R.string.player_sleep_timer_short)
    SleepTimerState.EndOfChapter -> stringResource(R.string.player_sleep_end_of_chapter)
    is SleepTimerState.Timed -> {
        val remaining by produceState(state.remainingMs(), state) {
            while (value > 0) {
                delay(1_000)
                value = state.remainingMs()
            }
        }
        formatClock(remaining)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(
    active: Boolean,
    onMinutes: (Int) -> Unit,
    onEndOfChapter: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(stringResource(R.string.player_sleep_timer), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SleepTimer.PRESET_MINUTES.forEach { minutes ->
                    AssistChip(onClick = { onMinutes(minutes) }, label = { Text(stringResource(R.string.player_sleep_minutes, minutes)) })
                }
                AssistChip(onClick = onEndOfChapter, label = { Text(stringResource(R.string.player_sleep_end_of_chapter)) })
                if (active) {
                    AssistChip(onClick = onCancel, label = { Text(stringResource(R.string.player_sleep_off)) })
                }
            }
        }
    }
}

private fun formatSpeed(speed: Float): String =
    String.format(Locale.getDefault(), if (speed * 100 % 10 == 0f) "%.1f×" else "%.2f×", speed)
