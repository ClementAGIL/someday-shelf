package com.clementagil.somedayshelf.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Brand colours, from the launcher icon.
val Cobalt = Color(0xFF28468A)
val Sunflower = Color(0xFFF8BC2C)
val BookCream = Color(0xFFF7EEDA)

// Light: cobalt primary, sunflower accents, warm paper surfaces.
internal val LightColors = lightColorScheme(
    primary = Cobalt,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBE2F9),
    onPrimaryContainer = Color(0xFF0B1E4A),
    // Sunflower is too light for text on paper: the secondary role uses a deep gold, and the
    // container role (Continue card, chips, progress tracks) a paler sunflower, so a track never looks full.
    secondary = Color(0xFF7D5800),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDE8A),
    onSecondaryContainer = Color(0xFF2A1D00),
    tertiary = Color(0xFF5B5D72),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFDF9F1),
    onBackground = Color(0xFF1B1C20),
    surface = Color(0xFFFDF9F1),
    onSurface = Color(0xFF1B1C20),
    surfaceVariant = Color(0xFFE9E3D5),
    onSurfaceVariant = Color(0xFF4A4740),
    surfaceContainer = Color(0xFFF6F0E3),
    surfaceContainerHigh = Color(0xFFF0E9DA),
    outline = Color(0xFF7B776E),
)

// Dark: deep navy surfaces, a light cobalt primary and the sunflower as secondary.
internal val DarkColors = darkColorScheme(
    primary = Color(0xFFB3C5FF),
    onPrimary = Color(0xFF0E2A63),
    primaryContainer = Cobalt,
    onPrimaryContainer = Color(0xFFDBE2F9),
    secondary = Sunflower,
    onSecondary = Color(0xFF3F2E00),
    secondaryContainer = Color(0xFF5C4300),
    onSecondaryContainer = Color(0xFFFFDF9E),
    tertiary = Color(0xFFC3C4DD),
    onTertiary = Color(0xFF2D2F42),
    background = Color(0xFF12141C),
    onBackground = Color(0xFFE3E2E9),
    surface = Color(0xFF12141C),
    onSurface = Color(0xFFE3E2E9),
    surfaceVariant = Color(0xFF45464F),
    onSurfaceVariant = Color(0xFFC6C5D0),
    surfaceContainer = Color(0xFF1E2029),
    surfaceContainerHigh = Color(0xFF292A33),
    outline = Color(0xFF90909A),
)
