package com.clementagil.somedayshelf.library

import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.model.LibrarySort
import com.clementagil.somedayshelf.core.model.ReadingStatus
import java.text.Normalizer

/** A shelf entry: an ebook or an audiobook, flattened for display. */
sealed interface LibraryItem {
    val id: Long
    val key: String
    val title: String
    val author: String?
    val coverPath: String?
    val status: ReadingStatus
    /** 0..1 */
    val progress: Float
    val lastActivityAt: Long?
    val dateAdded: Long
    val isMissing: Boolean
    /** Time left to finish, when known. */
    val timeLeftMs: Long?
    /** False when [timeLeftMs] is an estimate from the user's reading pace. */
    val isTimeLeftExact: Boolean

    data class Ebook(val book: BookEntity, override val timeLeftMs: Long? = null) : LibraryItem {
        override val id get() = book.id
        override val key get() = "book-${book.id}"
        override val title get() = book.title
        override val author get() = book.author
        override val coverPath get() = book.coverPath
        override val status get() = book.status
        override val progress get() = book.progressPercent.coerceIn(0f, 1f)
        override val lastActivityAt get() = book.lastOpenedAt
        override val dateAdded get() = book.dateAdded
        override val isMissing get() = book.isMissing
        override val isTimeLeftExact get() = false
    }

    data class Audio(val audiobook: AudiobookEntity, val listenedMs: Long) : LibraryItem {
        override val id get() = audiobook.id
        override val key get() = "audio-${audiobook.id}"
        override val title get() = audiobook.title
        override val author get() = audiobook.author
        override val coverPath get() = audiobook.coverPath
        override val status get() = audiobook.status
        override val progress
            get() = if (audiobook.totalDurationMs <= 0) 0f else (listenedMs.toFloat() / audiobook.totalDurationMs).coerceIn(0f, 1f)
        override val lastActivityAt get() = audiobook.lastPlayedAt
        override val dateAdded get() = audiobook.dateAdded
        override val isMissing get() = audiobook.isMissing
        // At 1× speed: the remaining length of the recording.
        override val timeLeftMs get() = audiobook.totalDurationMs.takeIf { it > 0 }?.let { (it - listenedMs).coerceAtLeast(0) }
        override val isTimeLeftExact get() = true
    }
}

/** Lowercase without accents, so "eloise" finds "Éloïse". */
fun String.searchKey(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase()

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** True when every word of [query] (already a [searchKey]) appears in the title or the author. */
fun LibraryItem.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val haystack = "$title ${author.orEmpty()}".searchKey()
    return query.split(' ').filter { it.isNotEmpty() }.all { it in haystack }
}

private val titleOrder = compareBy<LibraryItem, String>(String.CASE_INSENSITIVE_ORDER) { it.title }

fun List<LibraryItem>.sortedFor(sort: LibrarySort): List<LibraryItem> = when (sort) {
    // Most recently opened first; never-opened items follow, newest additions first.
    LibrarySort.LAST_OPENED -> sortedWith(
        compareByDescending<LibraryItem> { it.lastActivityAt ?: Long.MIN_VALUE }
            .thenByDescending { it.dateAdded }
            .then(titleOrder),
    )
    LibrarySort.TITLE -> sortedWith(titleOrder)
    // Items without an author go last.
    LibrarySort.AUTHOR -> sortedWith(
        compareBy<LibraryItem> { it.author == null }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.author.orEmpty() }
            .then(titleOrder),
    )
}
