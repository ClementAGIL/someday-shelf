package com.clementagil.somedayshelf.gamification

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.ui.components.bindingColorFor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A finished book or audiobook as it stands on the shelf. */
data class Spine(
    val key: String,
    val title: String,
    val author: String?,
    val finishedAt: Long,
    /** 0..1, how thick the book is (pages or listening hours). */
    val thickness: Float,
)

private val SHELF_HEIGHT = 120.dp
private val PLANK_HEIGHT = 10.dp
private val MIN_SPINE = 22.dp
private val MAX_SPINE = 44.dp
private val SPINE_GAP = 2.dp
private val SPINE_TEXT = Color(0xFFF3E3C7)
private val PLANK = Color(0xFF8A5A1F)
private val PLANK_SHADOW = Color(0xFF5E3C12)

private data class PlacedSpine(val spine: Spine, val rect: Rect)

/**
 * The trophy shelf: one spine per finished book, in finishing order, wrapping onto new shelves.
 * Heights vary deterministically per title so the shelf looks hand-filled but stays stable.
 */
@Composable
fun Bookshelf(spines: List<Spine>, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val locale = LocalConfiguration.current.locales[0]
    var selected by remember { mutableStateOf<Spine?>(null) }
    val description = pluralStringResource(R.plurals.bookshelf_description, spines.size, spines.size)

    Column(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthPx = with(density) { maxWidth.toPx() }
            val layout = remember(spines, widthPx) { layoutSpines(spines, widthPx, density) }
            val rows = (layout.maxOfOrNull { it.second } ?: 0) + 1
            val placed = layout.map { it.first }
            // Titles are measured once per layout, not on every draw.
            val titles = remember(placed) {
                val minWidth = with(density) { 18.dp.toPx() }
                val inset = with(density) { 28.dp.toPx() }
                placed.associate { (spine, rect) ->
                    spine.key to rect.takeIf { it.width >= minWidth }?.let {
                        measurer.measure(
                            spine.title,
                            style = TextStyle(color = SPINE_TEXT, fontSize = 10.sp, fontFamily = FontFamily.Serif),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            constraints = Constraints(maxWidth = (it.height - inset).toInt().coerceAtLeast(1)),
                        )
                    }
                }
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(SHELF_HEIGHT * rows)
                    .semantics { contentDescription = description }
                    .pointerInput(placed) {
                        detectTapGestures { tap -> selected = placed.firstOrNull { it.rect.contains(tap) }?.spine }
                    },
            ) {
                val shelf = SHELF_HEIGHT.toPx()
                val plank = PLANK_HEIGHT.toPx()
                repeat(rows) { row ->
                    val top = shelf * (row + 1) - plank
                    drawRect(PLANK, Offset(0f, top), Size(size.width, plank))
                    drawRect(PLANK_SHADOW, Offset(0f, top + plank * 0.7f), Size(size.width, plank * 0.3f))
                }
                placed.forEach { (spine, rect) ->
                    val color = bindingColorFor(spine.title)
                    drawRect(color, rect.topLeft, rect.size)
                    // Two gilt bands, like a cloth binding.
                    val band = 2.dp.toPx()
                    drawRect(SPINE_TEXT.copy(alpha = 0.6f), Offset(rect.left, rect.top + 8.dp.toPx()), Size(rect.width, band))
                    drawRect(SPINE_TEXT.copy(alpha = 0.6f), Offset(rect.left, rect.bottom - 10.dp.toPx()), Size(rect.width, band))
                    if (spine == selected) drawRect(Color.White.copy(alpha = 0.25f), rect.topLeft, rect.size)
                    titles[spine.key]?.let { text ->
                        // Titles run bottom-to-top along the spine.
                        rotate(-90f, pivot = rect.center) {
                            drawText(
                                text,
                                topLeft = Offset(rect.center.x - text.size.width / 2f, rect.center.y - text.size.height / 2f),
                            )
                        }
                    }
                }
            }
        }
        val current = selected
        Text(
            when {
                spines.isEmpty() -> stringResource(R.string.bookshelf_empty)
                current == null -> stringResource(R.string.bookshelf_hint)
                else -> {
                    val date = Instant.ofEpochMilli(current.finishedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                    current.author?.let { stringResource(R.string.bookshelf_selected, current.title, it, date) }
                        ?: stringResource(R.string.bookshelf_selected_no_author, current.title, date)
                }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Packs spines left to right, wrapping rows; returns each placement with its row index. */
private fun layoutSpines(
    spines: List<Spine>,
    widthPx: Float,
    density: androidx.compose.ui.unit.Density,
): List<Pair<PlacedSpine, Int>> = with(density) {
    val shelf = SHELF_HEIGHT.toPx()
    val usable = shelf - PLANK_HEIGHT.toPx() - 6.dp.toPx()
    val gap = SPINE_GAP.toPx()
    val margin = 8.dp.toPx()
    var x = margin
    var row = 0
    spines.map { spine ->
        val width = MIN_SPINE.toPx() + (MAX_SPINE.toPx() - MIN_SPINE.toPx()) * spine.thickness.coerceIn(0f, 1f)
        if (x + width > widthPx - margin && x > margin) {
            row++
            x = margin
        }
        // Deterministic height between 78 % and 100 % of the shelf.
        val heightFactor = 0.78f + (Math.floorMod(spine.title.hashCode() / 7, 23)) / 100f
        val height = usable * heightFactor.coerceAtMost(1f)
        val bottom = shelf * (row + 1) - PLANK_HEIGHT.toPx()
        val placed = PlacedSpine(spine, Rect(x, bottom - height, x + width, bottom))
        x += width + gap
        placed to row
    }
}
