package com.clementagil.somedayshelf.reader.common

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Receives a volume key press: `true` for volume down (next page), `false` for volume up. */
fun interface VolumeKeyHandler {
    fun onVolumeKey(forward: Boolean)
}

/**
 * Implemented by the host activity, which sees key events before any view does (an EPUB WebView
 * keeps the focus, so Compose key modifiers would never fire).
 */
interface VolumeKeyHost {
    fun setVolumeKeyHandler(handler: VolumeKeyHandler)

    /** Clears the handler only if it is still [handler], so a newer reader keeps its own. */
    fun clearVolumeKeyHandler(handler: VolumeKeyHandler)
}

/** While [enabled], volume down turns to the next page and volume up to the previous one. */
@Composable
fun VolumeKeyPaging(enabled: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    val host = LocalActivity.current as? VolumeKeyHost ?: return
    val previous by rememberUpdatedState(onPrevious)
    val next by rememberUpdatedState(onNext)
    DisposableEffect(host, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val handler = VolumeKeyHandler { forward -> if (forward) next() else previous() }
        host.setVolumeKeyHandler(handler)
        onDispose { host.clearVolumeKeyHandler(handler) }
    }
}
