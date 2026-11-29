package com.clementagil.somedayshelf.reader.txt

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints

/**
 * Splits plain text into screen pages for a given style and page size, measuring only bounded
 * chunks around the current position (books can be megabytes long).
 *
 * Pages always start at a line start of the layout from their own start, so a page renders exactly
 * as measured. Paging backwards measures the text that precedes the current page and keeps the last
 * page-height of lines, so backward boundaries may differ from forward ones (like most e-readers).
 */
class TxtPaginator(
    private val text: String,
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val widthPx: Int,
    private val heightPx: Int,
) {
    val length: Int get() = text.length

    /** End offset (exclusive) of the page starting at [start]. Always > start unless at the end. */
    fun pageEnd(start: Int): Int {
        if (start >= text.length) return text.length
        var chunk = INITIAL_CHUNK
        while (true) {
            val chunkEnd = minOf(text.length, start + chunk)
            val layout = measure(start, chunkEnd)
            val lastFitting = lastLineFitting(layout)
            // The whole chunk fits: more text is needed to fill the page.
            if (lastFitting == layout.lineCount - 1 && chunkEnd < text.length && chunk < MAX_CHUNK) {
                chunk *= 2
                continue
            }
            return start + layout.getLineEnd(lastFitting).coerceAtLeast(1)
        }
    }

    /** Start offset of the page that ends right before [end]. */
    fun pageStartBefore(end: Int): Int {
        if (end <= 0) return 0
        var chunk = INITIAL_CHUNK
        while (true) {
            val chunkStart = maxOf(0, end - chunk)
            val layout = measure(chunkStart, end)
            val lastLine = layout.lineCount - 1
            val bottom = layout.getLineBottom(lastLine)
            var first = lastLine
            while (first > 0 && bottom - layout.getLineTop(first - 1) <= heightPx) first--
            // The first measured line may be a partial line (the chunk cut a paragraph): widen the chunk.
            if (first == 0 && chunkStart > 0 && chunk < MAX_CHUNK) {
                chunk *= 2
                continue
            }
            return chunkStart + layout.getLineStart(first)
        }
    }

    private fun measure(from: Int, to: Int): TextLayoutResult = measurer.measure(
        text = text.substring(from, to),
        style = style,
        constraints = Constraints(maxWidth = widthPx),
    )

    /** Index of the last line whose bottom is inside the page (at least the first line). */
    private fun lastLineFitting(layout: TextLayoutResult): Int {
        var last = 0
        for (i in 0 until layout.lineCount) {
            if (layout.getLineBottom(i) <= heightPx) last = i else break
        }
        return last
    }

    private companion object {
        const val INITIAL_CHUNK = 4_000
        const val MAX_CHUNK = 64_000
    }
}
