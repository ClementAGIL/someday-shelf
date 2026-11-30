package com.clementagil.somedayshelf.reader.common

import android.content.Context
import android.media.AudioManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.core.content.getSystemService
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.player.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * While the volume keys turn pages, they can't change the volume of an audiobook playing in the
 * background: the reader then offers on-screen volume buttons instead.
 */
@HiltViewModel
class ReaderVolumeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    settings: SettingsRepository,
    player: PlayerConnection,
) : ViewModel() {
    private val audio = context.getSystemService<AudioManager>()

    val visible: StateFlow<Boolean> = combine(settings.readerSettings, player.state) { reader, playback ->
        reader.volumeKeysTurnPages && playback.isPlaying
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun volumeUp() = adjust(AudioManager.ADJUST_RAISE)

    fun volumeDown() = adjust(AudioManager.ADJUST_LOWER)

    // FLAG_SHOW_UI: the system volume panel shows the new level.
    private fun adjust(direction: Int) = audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
}

/** Volume buttons for the reader's top bar; shown only when needed (see [ReaderVolumeViewModel]). */
@Composable
fun ReaderVolumeActions(viewModel: ReaderVolumeViewModel = hiltViewModel()) {
    val visible by viewModel.visible.collectAsStateWithLifecycle()
    if (!visible) return
    IconButton(onClick = viewModel::volumeDown) {
        Icon(Icons.AutoMirrored.Outlined.VolumeDown, stringResource(R.string.reader_volume_down))
    }
    IconButton(onClick = viewModel::volumeUp) {
        Icon(Icons.AutoMirrored.Outlined.VolumeUp, stringResource(R.string.reader_volume_up))
    }
}
