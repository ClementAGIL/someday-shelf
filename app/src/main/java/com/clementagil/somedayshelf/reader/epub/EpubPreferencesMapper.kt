package com.clementagil.somedayshelf.reader.epub

import com.clementagil.somedayshelf.core.model.PageTheme
import com.clementagil.somedayshelf.core.model.ReaderFont
import com.clementagil.somedayshelf.core.model.ReaderSettings
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi

/** Maps the app's reader settings to Readium CSS preferences (constructor is experimental in Readium 3). */
@OptIn(ExperimentalReadiumApi::class)
fun ReaderSettings.toEpubPreferences(): EpubPreferences = EpubPreferences(
    fontFamily = when (font) {
        ReaderFont.ORIGINAL -> null
        ReaderFont.SERIF -> FontFamily.SERIF
        ReaderFont.SANS_SERIF -> FontFamily.SANS_SERIF
        ReaderFont.DYSLEXIC -> FontFamily.OPEN_DYSLEXIC
    },
    fontSize = fontScale.toDouble(),
    lineHeight = lineSpacing?.toDouble(),
    pageMargins = margins.toDouble(),
    // Readium only overrides line height when publisher styles are disabled.
    publisherStyles = lineSpacing == null,
    theme = when (pageTheme) {
        PageTheme.WHITE -> Theme.LIGHT
        PageTheme.SEPIA -> Theme.SEPIA
        PageTheme.BLACK -> Theme.DARK
    },
)
