package com.clementagil.somedayshelf.library

import com.clementagil.somedayshelf.core.database.dao.BookPace
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.model.BookFormat
import kotlin.math.roundToLong

/**
 * Estimates the reading time left in an ebook from the user's own pace: the pace on that book once
 * there is enough of it, else the pace on books of the same format (a PDF page, an EPUB position and
 * a comic page take very different times). Without enough history there is no estimate.
 */
class TimeLeftEstimator(paces: List<BookPace>) {

    private val byBook = paces.associateBy { it.bookId }

    private val byFormat: Map<BookFormat, Double> = paces
        .groupBy { it.format }
        .mapNotNull { (format, list) ->
            msPerPage(list.sumOf { it.durationMs }, list.sumOf { it.pages })?.let { format to it }
        }
        .toMap()

    fun remainingMs(book: BookEntity): Long? {
        val totalPages = book.totalPages?.takeIf { it > 0 } ?: return null
        val pace = byBook[book.id]?.let { msPerPage(it.durationMs, it.pages) } ?: byFormat[book.format] ?: return null
        val pagesLeft = totalPages * (1f - book.progressPercent.coerceIn(0f, 1f))
        return (pagesLeft * pace).roundToLong()
    }

    private fun msPerPage(durationMs: Long, pages: Int): Double? =
        if (durationMs >= MIN_SAMPLE_MS && pages >= MIN_SAMPLE_PAGES) durationMs.toDouble() / pages else null

    private companion object {
        const val MIN_SAMPLE_MS = 5 * 60_000L
        const val MIN_SAMPLE_PAGES = 5
    }
}
