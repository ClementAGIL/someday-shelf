package com.clementagil.somedayshelf.reader.txt

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.ReaderFont
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.reader.common.ImmersiveMode
import com.clementagil.somedayshelf.reader.common.KeepScreenOn
import com.clementagil.somedayshelf.reader.common.ReaderBrightness
import com.clementagil.somedayshelf.reader.common.ReaderChrome
import com.clementagil.somedayshelf.reader.common.ReaderError
import com.clementagil.somedayshelf.reader.common.ReaderLoading
import com.clementagil.somedayshelf.reader.common.ReaderSettingsSheet
import com.clementagil.somedayshelf.reader.common.ReaderVolumeActions
import com.clementagil.somedayshelf.reader.common.VolumeKeyPaging
import com.clementagil.somedayshelf.reader.common.background
import com.clementagil.somedayshelf.reader.common.foreground
import kotlin.math.abs

@Composable
fun TxtReaderDestination(onBack: () -> Unit, viewModel: TxtReaderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.readerSettings.collectAsStateWithLifecycle()
    when (val s = state) {
        TxtReaderState.Loading -> ReaderLoading()
        is TxtReaderState.Failed -> ReaderError(s.message, onBack)
        is TxtReaderState.Ready -> {
            val readerSettings = settings ?: return ReaderLoading()
            LifecycleStartEffect(viewModel) {
                viewModel.onReaderVisible()
                onStopOrDispose { viewModel.onReaderHidden() }
            }
            TxtReader(
                state = s,
                settings = readerSettings,
                onBack = onBack,
                onPageShown = viewModel::onPageShown,
                onSettingsChange = viewModel::updateReaderSettings,
            )
        }
    }
}

@Composable
private fun TxtReader(
    state: TxtReaderState.Ready,
    settings: ReaderSettings,
    onBack: () -> Unit,
    onPageShown: (start: Int, end: Int) -> Unit,
    onSettingsChange: (ReaderSettings) -> Unit,
) {
    var chromeVisible by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // The current page is identified by its start offset, which survives re-pagination.
    var pageStart by rememberSaveable(state.text.length) { mutableIntStateOf(state.initialOffset) }
    var forward by remember { mutableStateOf(true) }
    val style = rememberTxtStyle(settings)
    val measurer = rememberTextMeasurer(cacheSize = 0)

    ImmersiveMode(chromeVisible)
    KeepScreenOn(pageStart)
    ReaderBrightness(settings.brightness)

    BoxWithConstraints(Modifier.fillMaxSize().background(settings.pageTheme.background())) {
        val density = LocalDensity.current
        val horizontalPadding = (24 * settings.margins).dp
        val verticalPadding = 40.dp
        val pageWidthPx = with(density) { (maxWidth - horizontalPadding * 2).roundToPx() }
        val pageHeightPx = with(density) { (maxHeight - verticalPadding * 2).roundToPx() }
        val paginator = remember(state.text, style, pageWidthPx, pageHeightPx) {
            TxtPaginator(state.text, measurer, style, pageWidthPx, pageHeightPx)
        }
        val pageEnd = remember(paginator, pageStart) { paginator.pageEnd(pageStart) }

        LaunchedEffect(pageStart, pageEnd) { onPageShown(pageStart, pageEnd) }

        // Gesture handlers outlive this composition (keyed on the paginator only), so they must read
        // the current page from state rather than capture pageEnd.
        fun next() {
            val end = paginator.pageEnd(pageStart)
            if (end < paginator.length) {
                forward = true
                pageStart = end
            }
        }
        fun previous() {
            if (pageStart > 0) {
                forward = false
                pageStart = paginator.pageStartBefore(pageStart)
            }
        }

        VolumeKeyPaging(settings.volumeKeysTurnPages, onPrevious = ::previous, onNext = ::next)

        var dragTotal by remember { mutableFloatStateOf(0f) }
        AnimatedContent(
            targetState = pageStart,
            transitionSpec = {
                val direction = if (forward) 1 else -1
                slideInHorizontally { it * direction } togetherWith slideOutHorizontally { -it * direction }
            },
            label = "txt-page",
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(paginator) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onHorizontalDrag = { _, dx -> dragTotal += dx },
                        onDragEnd = {
                            if (abs(dragTotal) > SWIPE_THRESHOLD_PX) if (dragTotal < 0) next() else previous()
                        },
                    )
                }
                .pointerInput(paginator) {
                    detectTapGestures { offset ->
                        when {
                            offset.x < size.width * EDGE_FRACTION -> previous()
                            offset.x > size.width * (1 - EDGE_FRACTION) -> next()
                            else -> chromeVisible = !chromeVisible
                        }
                    }
                },
        ) { start ->
            val end = remember(paginator, start) { paginator.pageEnd(start) }
            Box(Modifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = verticalPadding)) {
                Text(state.text.substring(start, end), style = style)
            }
        }

        ReaderChrome(
            visible = chromeVisible,
            title = state.title,
            onBack = onBack,
            positionLabel = null,
            progress = pageEnd.toFloat() / paginator.length,
            onSeek = { fraction ->
                // Land on a word boundary: pages must start where a line can start.
                val target = (fraction * paginator.length).toInt().coerceIn(0, (paginator.length - 1).coerceAtLeast(0))
                val start = state.text.lastIndexOfAny(charArrayOf(' ', '\n'), target).let { if (it < 0) 0 else it + 1 }
                    .coerceAtMost((paginator.length - 1).coerceAtLeast(0))
                forward = start >= pageStart
                pageStart = start
            },
            actions = {
                ReaderVolumeActions()
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Outlined.FormatSize, stringResource(R.string.reader_settings))
                }
            },
        )
    }

    if (showSettings) {
        ReaderSettingsSheet(settings = settings, onChange = onSettingsChange, onDismiss = { showSettings = false })
    }
}

@Composable
private fun rememberTxtStyle(settings: ReaderSettings): TextStyle {
    val assets = LocalContext.current.assets
    return remember(settings, assets) {
        val fontSize = (BASE_FONT_SP * settings.fontScale).sp
        TextStyle(
            color = settings.pageTheme.foreground(),
            fontSize = fontSize,
            lineHeight = fontSize * (settings.lineSpacing ?: DEFAULT_LINE_SPACING),
            fontFamily = when (settings.font) {
                ReaderFont.ORIGINAL, ReaderFont.SERIF -> FontFamily.Serif
                ReaderFont.SANS_SERIF -> FontFamily.SansSerif
                // Bundled by Readium (merged into our assets).
                ReaderFont.DYSLEXIC -> FontFamily(Font(OPEN_DYSLEXIC_ASSET, assets))
            },
            hyphens = Hyphens.Auto,
            lineBreak = LineBreak.Paragraph,
        )
    }
}

private const val BASE_FONT_SP = 18f
private const val DEFAULT_LINE_SPACING = 1.5f
private const val SWIPE_THRESHOLD_PX = 60f
private const val EDGE_FRACTION = 0.25f
private const val OPEN_DYSLEXIC_ASSET = "readium/fonts/OpenDyslexic-Regular.otf"
