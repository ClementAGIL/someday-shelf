package com.clementagil.somedayshelf.core.model

enum class PageTheme { WHITE, SEPIA, BLACK }

enum class ReaderFont { ORIGINAL, SERIF, SANS_SERIF, DYSLEXIC }

/**
 * Reader preferences. Typography applies to reflowable readers (EPUB, TXT), which map it to their
 * own engine; the rest applies to every reader. Values are always kept inside the ranges below.
 */
data class ReaderSettings(
    val fontScale: Float = 1f,
    val font: ReaderFont = ReaderFont.ORIGINAL,
    /** Null keeps the book's own line spacing. */
    val lineSpacing: Float? = null,
    val margins: Float = 1f,
    val pageTheme: PageTheme = PageTheme.WHITE,
    val volumeKeysTurnPages: Boolean = false,
    /** Reader window brightness in [MIN_BRIGHTNESS]..1; null follows the system brightness. */
    val brightness: Float? = null,
) {
    companion object {
        const val MIN_FONT_SCALE = 0.75f
        const val MAX_FONT_SCALE = 2.5f
        const val FONT_SCALE_STEP = 0.125f
        val LINE_SPACINGS = listOf(1.2f, 1.5f, 1.8f)
        val MARGINS = listOf(0.5f, 1f, 1.5f)

        /** Never fully dark: a black screen would look like the app froze. */
        const val MIN_BRIGHTNESS = 0.05f
        const val BRIGHTNESS_STEP = 0.05f
    }
}
