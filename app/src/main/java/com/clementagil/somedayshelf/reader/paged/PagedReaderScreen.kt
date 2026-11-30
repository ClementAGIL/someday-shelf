package com.clementagil.somedayshelf.reader.paged

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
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

/** Fixed-layout reader (PDF, comics): horizontal pager of zoomable page bitmaps. */
@Composable
fun PagedReaderDestination(viewModel: PagedReaderViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.readerSettings.collectAsStateWithLifecycle()
    when (val s = state) {
        PagedReaderState.Loading -> ReaderLoading()
        is PagedReaderState.Failed -> ReaderError(s.message, onBack)
        is PagedReaderState.Ready -> {
            val readerSettings = settings ?: return ReaderLoading()
            LifecycleStartEffect(viewModel) {
                viewModel.onReaderVisible()
                onStopOrDispose { viewModel.onReaderHidden() }
            }
            PagedReader(s, readerSettings, onBack, viewModel::onPageChanged, viewModel::updateReaderSettings)
        }
    }
}

@Composable
private fun PagedReader(
    state: PagedReaderState.Ready,
    settings: ReaderSettings,
    onBack: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onSettingsChange: (ReaderSettings) -> Unit,
) {
    var chromeVisible by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = state.initialPage) { state.source.pageCount }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect(onPageChanged)
    }
    ImmersiveMode(chromeVisible)
    KeepScreenOn(pagerState.settledPage)
    ReaderBrightness(settings.brightness)
    VolumeKeyPaging(
        enabled = settings.volumeKeysTurnPages,
        onPrevious = { scope.launch { pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0)) } },
        onNext = {
            scope.launch { pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(state.source.pageCount - 1)) }
        },
    )

    Box(Modifier.fillMaxSize().background(Color(0xFF303030))) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            // While a page is zoomed, horizontal drags pan the page instead of turning it.
            userScrollEnabled = !zoomed,
            key = { it },
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            ZoomablePage(
                source = state.source,
                index = index,
                isCurrent = index == pagerState.currentPage,
                onZoomChanged = { if (index == pagerState.currentPage) zoomed = it },
                onTap = { chromeVisible = !chromeVisible },
            )
        }
        ReaderChrome(
            visible = chromeVisible,
            title = state.title,
            onBack = onBack,
            positionLabel = stringResource(R.string.reader_page_of, pagerState.currentPage + 1, state.source.pageCount),
            progress = (pagerState.currentPage + 1f) / state.source.pageCount,
            onSeek = { fraction ->
                scope.launch { pagerState.scrollToPage((fraction * (state.source.pageCount - 1)).roundToInt()) }
            },
            actions = {
                ReaderVolumeActions()
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Outlined.Tune, stringResource(R.string.reader_settings))
                }
            },
        )
    }
    if (showSettings) {
        ReaderSettingsSheet(settings = settings, onChange = onSettingsChange, onDismiss = { showSettings = false }, reflowable = false)
    }
}

@Composable
private fun ZoomablePage(
    source: PageSource,
    index: Int,
    isCurrent: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        val heightPx = with(LocalDensity.current) { maxHeight.roundToPx() }
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val isZoomed = scale > 1.01f

        // Leaving a page resets its zoom.
        LaunchedEffect(isCurrent) {
            if (!isCurrent) {
                scale = 1f
                offset = Offset.Zero
            }
        }
        LaunchedEffect(isZoomed) { onZoomChanged(isZoomed) }

        var failed by remember(source, index) { mutableStateOf(false) }
        val base by produceState<Bitmap?>(null, source, index, widthPx) {
            value = source.render(index, widthPx).also { failed = it == null }
        }
        // A sharper, uncached rendering while zoomed in.
        val sharp by produceState<Bitmap?>(null, source, index, widthPx, isZoomed) {
            value = if (isZoomed) source.render(index, widthPx * 2, cached = false) else null
        }

        val transformState = rememberTransformableState { centroid, zoomChange, panChange, _ ->
            val newScale = (scale * zoomChange).coerceIn(1f, MAX_ZOOM)
            val appliedZoom = newScale / scale
            // Zoom around the fingers: keep the content under the centroid in place (origin = centre).
            val fromCenter = centroid - Offset(widthPx / 2f, heightPx / 2f)
            val moved = offset * appliedZoom + fromCenter * (1f - appliedZoom) + panChange
            val maxX = (newScale - 1f) * widthPx / 2f
            val maxY = (newScale - 1f) * heightPx / 2f
            scale = newScale
            offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
        }

        val bitmap = sharp ?: base
        if (bitmap == null) {
            if (failed) {
                Icon(
                    Icons.Outlined.BrokenImage,
                    contentDescription = stringResource(R.string.reader_page_unreadable),
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
            } else {
                CircularProgressIndicator()
            }
        } else {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.reader_page_of, index + 1, source.pageCount),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onTap() },
                            onDoubleTap = {
                                if (scale > 1.01f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = DOUBLE_TAP_ZOOM
                                }
                            },
                        )
                    }
                    // Pinch always zooms; panning is only claimed while zoomed so the pager can swipe.
                    .transformable(transformState, canPan = { isZoomed })
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        }
    }
}

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.5f
