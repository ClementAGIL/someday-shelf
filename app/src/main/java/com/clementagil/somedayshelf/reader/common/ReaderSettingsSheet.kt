package com.clementagil.somedayshelf.reader.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.PageTheme
import com.clementagil.somedayshelf.core.model.ReaderFont
import com.clementagil.somedayshelf.core.model.ReaderSettings
import kotlin.math.roundToInt

/** Page background / text colours, shared by readers that draw their own pages (TXT). */
fun PageTheme.background(): Color = when (this) {
    PageTheme.WHITE -> Color(0xFFFFFFFF)
    PageTheme.SEPIA -> Color(0xFFFAF4E8)
    PageTheme.BLACK -> Color(0xFF000000)
}

fun PageTheme.foreground(): Color = when (this) {
    PageTheme.WHITE -> Color(0xFF121212)
    PageTheme.SEPIA -> Color(0xFF121212)
    PageTheme.BLACK -> Color(0xFFFEFEFE)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    settings: ReaderSettings,
    onChange: (ReaderSettings) -> Unit,
    onDismiss: () -> Unit,
    /** False for fixed-layout books (PDF, comics), which have no typography to adjust. */
    reflowable: Boolean = true,
) {
    // Fully expanded: the page-theme row would otherwise sit below the fold.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (reflowable) TypographySections(settings, onChange)
            Section(R.string.reader_settings_brightness) {
                BrightnessRow(settings.brightness) { onChange(settings.copy(brightness = it)) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable { onChange(settings.copy(volumeKeysTurnPages = !settings.volumeKeysTurnPages)) }
                    .semantics(mergeDescendants = true) {},
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_settings_volume_keys), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.reader_settings_volume_keys_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.volumeKeysTurnPages, onCheckedChange = null, modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
}

/** Slider in 5 % steps (each step is persisted, so dragging doesn't write on every frame) + a "System" chip. */
@Composable
private fun BrightnessRow(brightness: Float?, onChange: (Float?) -> Unit) {
    val label = stringResource(R.string.reader_settings_brightness)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.BrightnessLow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        var dragging by remember { mutableStateOf(false) }
        val state = remember { SliderState(brightness ?: DEFAULT_SLIDER_BRIGHTNESS, 0, ReaderSettings.MIN_BRIGHTNESS..1f) }
        if (!dragging) state.value = brightness ?: DEFAULT_SLIDER_BRIGHTNESS
        Slider(
            state = state,
            onValueChange = { value ->
                dragging = true
                state.value = value
                val snapped = ((value / ReaderSettings.BRIGHTNESS_STEP).roundToInt() * ReaderSettings.BRIGHTNESS_STEP)
                    .coerceIn(ReaderSettings.MIN_BRIGHTNESS, 1f)
                if (snapped != brightness) onChange(snapped)
            },
            onValueChangeFinished = { dragging = false },
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        FilterChip(
            selected = brightness == null,
            onClick = { onChange(null) },
            label = { Text(stringResource(R.string.reader_settings_brightness_system)) },
        )
    }
}

/** Where the slider sits while the system brightness is in use. */
private const val DEFAULT_SLIDER_BRIGHTNESS = 0.5f

@Composable
private fun TypographySections(settings: ReaderSettings, onChange: (ReaderSettings) -> Unit) {
    Section(R.string.reader_settings_font_size) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { onChange(settings.copy(fontScale = (settings.fontScale - ReaderSettings.FONT_SCALE_STEP).coerceAtLeast(ReaderSettings.MIN_FONT_SCALE))) },
                enabled = settings.fontScale > ReaderSettings.MIN_FONT_SCALE,
            ) { Icon(Icons.Filled.Remove, stringResource(R.string.reader_settings_smaller)) }
            Text(
                stringResource(R.string.reader_percent, (settings.fontScale * 100).roundToInt()),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(88.dp),
            )
            FilledTonalIconButton(
                onClick = { onChange(settings.copy(fontScale = (settings.fontScale + ReaderSettings.FONT_SCALE_STEP).coerceAtMost(ReaderSettings.MAX_FONT_SCALE))) },
                enabled = settings.fontScale < ReaderSettings.MAX_FONT_SCALE,
            ) { Icon(Icons.Filled.Add, stringResource(R.string.reader_settings_larger)) }
        }
    }
    Section(R.string.reader_settings_font) {
        Chips(
            options = ReaderFont.entries,
            selected = settings.font,
            label = {
                when (it) {
                    ReaderFont.ORIGINAL -> R.string.reader_settings_original
                    ReaderFont.SERIF -> R.string.reader_settings_font_serif
                    ReaderFont.SANS_SERIF -> R.string.reader_settings_font_sans
                    ReaderFont.DYSLEXIC -> R.string.reader_settings_font_dyslexic
                }
            },
            onSelect = { onChange(settings.copy(font = it)) },
        )
    }
    Section(R.string.reader_settings_line_spacing) {
        Chips(
            options = listOf<Float?>(null) + ReaderSettings.LINE_SPACINGS,
            selected = settings.lineSpacing,
            label = {
                when (it) {
                    null -> R.string.reader_settings_original
                    ReaderSettings.LINE_SPACINGS[0] -> R.string.reader_settings_compact
                    ReaderSettings.LINE_SPACINGS[1] -> R.string.reader_settings_normal
                    else -> R.string.reader_settings_relaxed
                }
            },
            onSelect = { onChange(settings.copy(lineSpacing = it)) },
        )
    }
    Section(R.string.reader_settings_margins) {
        Chips(
            options = ReaderSettings.MARGINS,
            selected = settings.margins,
            label = {
                when (it) {
                    ReaderSettings.MARGINS[0] -> R.string.reader_settings_narrow
                    ReaderSettings.MARGINS[1] -> R.string.reader_settings_normal
                    else -> R.string.reader_settings_wide
                }
            },
            onSelect = { onChange(settings.copy(margins = it)) },
        )
    }
    Section(R.string.reader_settings_page) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PageTheme.entries.forEach { theme ->
                PageThemeSwatch(theme, selected = theme == settings.pageTheme) { onChange(settings.copy(pageTheme = theme)) }
            }
        }
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(stringResource(label(option))) })
        }
    }
}

@Composable
private fun PageThemeSwatch(theme: PageTheme, selected: Boolean, onClick: () -> Unit) {
    val name = stringResource(
        when (theme) {
            PageTheme.WHITE -> R.string.reader_settings_page_white
            PageTheme.SEPIA -> R.string.reader_settings_page_sepia
            PageTheme.BLACK -> R.string.reader_settings_page_black
        },
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = theme.background(),
        border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .size(56.dp)
            .semantics {
                contentDescription = name
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = theme.foreground(), modifier = Modifier.padding(14.dp))
        }
    }
}
