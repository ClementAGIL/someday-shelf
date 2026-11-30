package com.clementagil.somedayshelf.reader.epub

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.reader.common.ImmersiveMode
import com.clementagil.somedayshelf.reader.common.KeepScreenOn
import com.clementagil.somedayshelf.reader.common.ReaderBrightness
import com.clementagil.somedayshelf.reader.common.ReaderChrome
import com.clementagil.somedayshelf.reader.common.ReaderError
import com.clementagil.somedayshelf.core.model.ReaderSettings
import com.clementagil.somedayshelf.reader.common.ReaderLoading
import com.clementagil.somedayshelf.reader.common.ReaderSettingsSheet
import com.clementagil.somedayshelf.reader.common.ReaderVolumeActions
import com.clementagil.somedayshelf.reader.common.VolumeKeyPaging
import com.clementagil.somedayshelf.reader.readium.ReadiumNavigatorHost
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.util.AbsoluteUrl

@Composable
fun EpubReaderDestination(onBack: () -> Unit, viewModel: EpubReaderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val position by viewModel.position.collectAsStateWithLifecycle()
    val settings by viewModel.readerSettings.collectAsStateWithLifecycle()
    var chromeVisible by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showContents by rememberSaveable { mutableStateOf(false) }

    when (val s = state) {
        EpubReaderState.Loading -> ReaderLoading()
        is EpubReaderState.Failed -> ReaderError(s.message, onBack)
        is EpubReaderState.Ready -> {
            val readerSettings = settings ?: return ReaderLoading()
            // Only a successfully opened book counts as reading time.
            LifecycleStartEffect(viewModel) {
                viewModel.onReaderVisible()
                onStopOrDispose { viewModel.onReaderHidden() }
            }
            ImmersiveMode(chromeVisible)
            KeepScreenOn(position)
            ReaderBrightness(readerSettings.brightness)
            Box(Modifier.fillMaxSize()) {
                EpubNavigator(
                    state = s,
                    initialLocator = remember(s) { viewModel.currentLocator() },
                    settings = readerSettings,
                    onLocatorChanged = viewModel::onLocatorChanged,
                    onCenterTap = { chromeVisible = !chromeVisible },
                    jumps = viewModel.jumps,
                )
                ReaderChrome(
                    visible = chromeVisible,
                    title = s.title,
                    onBack = onBack,
                    positionLabel = position?.let { pos ->
                        val page = if (pos.page != null && pos.pageCount != null) {
                            stringResource(R.string.reader_page_of, pos.page, pos.pageCount)
                        } else {
                            null
                        }
                        listOfNotNull(pos.chapter, page).joinToString(" · ").ifEmpty { null }
                    },
                    progress = position?.progress,
                    onSeek = viewModel::seekTo,
                    actions = {
                        ReaderVolumeActions()
                        if (s.tableOfContents.isNotEmpty()) {
                            IconButton(onClick = { showContents = true }) {
                                Icon(Icons.AutoMirrored.Outlined.List, stringResource(R.string.reader_contents))
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Outlined.FormatSize, stringResource(R.string.reader_settings))
                        }
                    },
                )
            }
            if (showContents) {
                ContentsSheet(
                    entries = s.tableOfContents,
                    onSelect = { entry ->
                        viewModel.goTo(entry)
                        showContents = false
                    },
                    onDismiss = { showContents = false },
                )
            }
            if (showSettings) {
                ReaderSettingsSheet(
                    settings = readerSettings,
                    onChange = viewModel::updateReaderSettings,
                    onDismiss = { showSettings = false },
                )
            }
        }
    }
}

/** Books may only open web pages: other schemes (intent:, file:, tel:…) are ignored. */
private fun openWebLink(context: Context, url: String) {
    val uri = url.toUri()
    if (uri.scheme != "http" && uri.scheme != "https") return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing sensible to do.
    }
}

// Input listeners and DirectionalNavigationAdapter are marked experimental in Readium 3.
@OptIn(ExperimentalReadiumApi::class)
@Composable
private fun EpubNavigator(
    state: EpubReaderState.Ready,
    initialLocator: org.readium.r2.shared.publication.Locator?,
    settings: ReaderSettings,
    onLocatorChanged: (org.readium.r2.shared.publication.Locator) -> Unit,
    onCenterTap: () -> Unit,
    jumps: Flow<JumpRequest>,
) {
    val context = LocalContext.current
    val fragmentFactory = remember(state.publication) {
        EpubNavigatorFactory(state.publication).createFragmentFactory(
            initialLocator = initialLocator,
            initialPreferences = settings.toEpubPreferences(),
            listener = object : EpubNavigatorFragment.Listener {
                override fun onExternalLinkActivated(url: AbsoluteUrl) = openWebLink(context, url.toString())
            },
        )
    }
    var navigator by remember { mutableStateOf<EpubNavigatorFragment?>(null) }

    ReadiumNavigatorHost(
        fragmentFactory = fragmentFactory,
        fragmentClass = EpubNavigatorFragment::class.java,
        onFragmentReady = { fragment ->
            // Edge taps and arrow/volume keys turn pages; remaining taps toggle the chrome.
            fragment.addInputListener(DirectionalNavigationAdapter(fragment))
            fragment.addInputListener(object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    onCenterTap()
                    return true
                }
            })
            navigator = fragment
        },
        modifier = Modifier.fillMaxSize(),
    )

    LaunchedEffect(navigator) {
        navigator?.currentLocator?.collect(onLocatorChanged)
    }
    VolumeKeyPaging(
        enabled = settings.volumeKeysTurnPages && navigator != null,
        onPrevious = { navigator?.goBackward(animated = true) },
        onNext = { navigator?.goForward(animated = true) },
    )
    LaunchedEffect(navigator) {
        val nav = navigator ?: return@LaunchedEffect
        jumps.collect { jump ->
            when (jump) {
                is JumpRequest.ToLocator -> nav.go(jump.locator, animated = false)
                is JumpRequest.ToLink -> nav.go(jump.link, animated = false)
            }
        }
    }
    LaunchedEffect(navigator, settings) {
        navigator?.submitPreferences(settings.toEpubPreferences())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContentsSheet(entries: List<TocEntry>, onSelect: (TocEntry) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.reader_contents),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            items(entries) { entry ->
                Text(
                    entry.title,
                    style = if (entry.depth == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(entry) }
                        .padding(start = (24 + 16 * entry.depth.coerceAtMost(4)).dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
                )
            }
        }
    }
}
