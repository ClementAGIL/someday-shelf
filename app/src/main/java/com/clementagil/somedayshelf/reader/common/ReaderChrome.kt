package com.clementagil.somedayshelf.reader.common

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.clementagil.somedayshelf.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Hides the system bars while reading (swipe from an edge reveals them temporarily) and shows them
 * together with the reader chrome. Restores them when the reader closes.
 */
@Composable
fun ImmersiveMode(chromeVisible: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    LaunchedEffect(chromeVisible) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (chromeVisible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(controller) {
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/**
 * Keeps the screen awake while reading. [lastPageTurn] changes on every page turn; after
 * [KEEP_SCREEN_ON_MS] without one, the normal screen timeout applies again so a book left open
 * doesn't drain the battery.
 */
@Composable
fun KeepScreenOn(lastPageTurn: Any?) {
    val view = LocalView.current
    LaunchedEffect(view, lastPageTurn) {
        view.keepScreenOn = true
        delay(KEEP_SCREEN_ON_MS)
        view.keepScreenOn = false
    }
    DisposableEffect(view) {
        onDispose { view.keepScreenOn = false }
    }
}

private const val KEEP_SCREEN_ON_MS = 10 * 60_000L

/** Overrides the brightness of the reader window only ([brightness] null = system); restored on exit. */
@Composable
fun ReaderBrightness(brightness: Float?) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, brightness) {
        window.attributes = window.attributes.apply {
            screenBrightness = brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        onDispose {
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
}

/** Overlay chrome shared by all readers: top bar with title/actions, bottom bar with position. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.ReaderChrome(
    visible: Boolean,
    title: String,
    onBack: () -> Unit,
    positionLabel: String?,
    progress: Float?,
    actions: @Composable RowScope.() -> Unit = {},
    /** When set, the progress bar becomes a slider; called with the target fraction (0..1) on release. */
    onSeek: ((Float) -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                }
            },
            actions = actions,
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                if (progress != null && onSeek != null) {
                    SeekBar(progress, onSeek)
                } else if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        drawStopIndicator = {},
                    )
                }
                Text(
                    listOfNotNull(positionLabel, progress?.let { stringResource(R.string.reader_percent, (it * 100).roundToInt()) })
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** Follows [progress] until dragged; seeks once when the finger is lifted. */
@Composable
private fun SeekBar(progress: Float, onSeek: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val state = remember { SliderState(progress.coerceIn(0f, 1f)) }
    if (!dragging) state.value = progress.coerceIn(0f, 1f)
    val label = stringResource(R.string.reader_seek)
    Slider(
        state = state,
        onValueChange = {
            dragging = true
            state.value = it
        },
        onValueChangeFinished = {
            onSeek(state.value)
            dragging = false
        },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
    )
}

@Composable
fun ReaderLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ReaderError(message: Int, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(message), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.action_back)) }
        }
    }
}
