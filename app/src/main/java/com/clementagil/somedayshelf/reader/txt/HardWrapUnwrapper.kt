package com.clementagil.somedayshelf.reader.txt

/**
 * Plain-text books (e.g. Project Gutenberg) are often hard-wrapped at ~70 columns, which renders as
 * ragged half-lines at reading font sizes. When the text looks hard-wrapped, lines inside a paragraph
 * are joined; blank lines (paragraph breaks) and indented lines (poetry, quotes) are kept as is.
 */
object HardWrapUnwrapper {

    fun unwrapIfHardWrapped(text: String): String = if (looksHardWrapped(text)) unwrap(text) else text

    private fun looksHardWrapped(text: String): Boolean {
        val lines = text.lineSequence().filter { it.isNotBlank() }.take(SAMPLE_LINES).toList()
        if (lines.size < MIN_SAMPLE) return false
        val wrapped = lines.count { it.length in WRAP_WIDTHS }
        return wrapped >= lines.size * WRAPPED_SHARE
    }

    private fun unwrap(text: String): String {
        val out = StringBuilder(text.length)
        var previousJoinable = false
        for (line in text.split('\n')) {
            val joinable = line.isNotBlank() && !line.first().isWhitespace()
            if (out.isNotEmpty()) out.append(if (previousJoinable && joinable) ' ' else '\n')
            out.append(if (joinable) line.trimEnd() else line)
            previousJoinable = joinable
        }
        return out.toString()
    }

    private const val SAMPLE_LINES = 2_000
    private const val MIN_SAMPLE = 20
    private const val WRAPPED_SHARE = 0.5
    private val WRAP_WIDTHS = 55..80
}
