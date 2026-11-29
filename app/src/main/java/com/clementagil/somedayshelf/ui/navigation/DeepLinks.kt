package com.clementagil.somedayshelf.ui.navigation

import android.content.Context
import android.content.Intent
import com.clementagil.somedayshelf.MainActivity
import com.clementagil.somedayshelf.core.model.BookFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-app destinations reachable from outside (notifications). */
sealed interface DeepLink {
    data class Book(val bookId: Long, val format: String) : DeepLink
    data class Audiobook(val audiobookId: Long) : DeepLink
}

/**
 * Builds and parses deep-link intents to [MainActivity]. Extras come from an exported activity, so
 * they are validated (positive ids, known formats); the destinations themselves handle missing items.
 */
object DeepLinks {
    private const val EXTRA_BOOK_ID = "deeplink_book_id"
    private const val EXTRA_BOOK_FORMAT = "deeplink_book_format"
    private const val EXTRA_AUDIOBOOK_ID = "deeplink_audiobook_id"

    private val _pending = MutableStateFlow<DeepLink?>(null)

    /** The link waiting to be handled by the navigation host. */
    val pending: StateFlow<DeepLink?> = _pending.asStateFlow()

    fun openBook(context: Context, bookId: Long, format: String): Intent =
        Intent(context, MainActivity::class.java).putExtra(EXTRA_BOOK_ID, bookId).putExtra(EXTRA_BOOK_FORMAT, format)

    fun openAudiobook(context: Context, audiobookId: Long): Intent =
        Intent(context, MainActivity::class.java).putExtra(EXTRA_AUDIOBOOK_ID, audiobookId)

    /** Called by the activity for its launch and new intents. */
    fun handle(intent: Intent?) {
        intent ?: return
        val bookId = intent.getLongExtra(EXTRA_BOOK_ID, -1)
        val format = intent.getStringExtra(EXTRA_BOOK_FORMAT)
        val audiobookId = intent.getLongExtra(EXTRA_AUDIOBOOK_ID, -1)
        _pending.value = when {
            bookId > 0 && BookFormat.entries.any { it.name == format } -> DeepLink.Book(bookId, requireNotNull(format))
            audiobookId > 0 -> DeepLink.Audiobook(audiobookId)
            else -> return
        }
        // Consumed: a recreated activity must not navigate again.
        intent.removeExtra(EXTRA_BOOK_ID)
        intent.removeExtra(EXTRA_BOOK_FORMAT)
        intent.removeExtra(EXTRA_AUDIOBOOK_ID)
    }

    fun consumed() {
        _pending.value = null
    }
}
