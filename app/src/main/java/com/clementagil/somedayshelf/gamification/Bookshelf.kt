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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import kotlin.math.ln
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A finished book or audiobook as it stands on the shelf. */
data class Spine(
    val key: String,
    val title: String,
    val author: String?,
    val finishedAt: Long,
    /** 0..1, how thick the book is (pages or listening hours, see [spineThickness]). */
    val thickness: Float,
    val isAudio: Boolean = false,
)

/**
 * Thickness on a log scale, so a 40-page novella and a 1,200-page epic (or a 30-minute and a 30-hour
 * audiobook) both look like what they are, while ordinary books still differ visibly. Null = unknown.
 */
fun spineThickness(pages: Int?): Float =
    pages?.takeIf { it > 0 }?.let { logScale(it.toFloat(), THIN_PAGES, THICK_PAGES) } ?: UNKNOWN_THICKNESS

fun spineThicknessForAudio(durationMs: Long): Float =
    durationMs.takeIf { it > 0 }?.let { logScale(it / 60_000f, THIN_MINUTES, THICK_MINUTES) } ?: UNKNOWN_THICKNESS

private fun logScale(value: Float, thin: Float, thick: Float): Float =
    (ln(value / thin) / ln(thick / thin)).coerceIn(0f, 1f)

private const val THIN_PAGES = 40f
private const val THICK_PAGES = 1_200f
private const val THIN_MINUTES = 30f
private const val THICK_MINUTES = 30f * 60f
private const val UNKNOWN_THICKNESS = 0.35f

private val SHELF_HEIGHT = 120.dp
private val PLANK_HEIGHT = 10.dp
private val MIN_SPINE = 16.dp
private val MAX_SPINE = 54.dp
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
                val badgeSpace = with(density) { AUDIO_BADGE_SPACE.toPx() }
                placed.associate { (spine, rect) ->
                    val reserved = inset + if (spine.isAudio) badgeSpace else 0f
                    spine.key to rect.takeIf { it.width >= minWidth }?.let {
                        measurer.measure(
                            spine.title,
                            style = TextStyle(color = SPINE_TEXT, fontSize = 10.sp, fontFamily = FontFamily.Serif),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            constraints = Constraints(maxWidth = (it.height - reserved).toInt().coerceAtLeast(1)),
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
                    // Audiobooks carry a small "play" medallion near the top; their title sits below it.
                    val textCenter = if (spine.isAudio) {
                        drawAudioBadge(rect, color)
                        rect.center + Offset(0f, AUDIO_BADGE_SPACE.toPx() / 2)
                    } else {
                        rect.center
                    }
                    titles[spine.key]?.let { text ->
                        // Titles run bottom-to-top along the spine.
                        rotate(-90f, pivot = textCenter) {
                            drawText(
                                text,
                                topLeft = Offset(textCenter.x - text.size.width / 2f, textCenter.y - text.size.height / 2f),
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

private val AUDIO_BADGE_SPACE = 16.dp

private fun DrawScope.drawAudioBadge(rect: Rect, spineColor: Color) {
    val radius = minOf(rect.width * 0.34f, 6.dp.toPx())
    val center = Offset(rect.center.x, rect.top + 12.dp.toPx() + radius)
    drawCircle(SPINE_TEXT, radius, center)
    val r = radius * 0.5f
    val triangle = Path().apply {
        moveTo(center.x - r * 0.6f, center.y - r)
        lineTo(center.x + r, center.y)
        lineTo(center.x - r * 0.6f, center.y + r)
        close()
    }
    drawPath(triangle, spineColor)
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
        // Deterministic height between 62 % and 100 % of the shelf, like a real mix of formats.
        val heightFactor = 0.62f + Math.floorMod(spine.title.hashCode() / 7, 39) / 100f
        val height = usable * heightFactor.coerceAtMost(1f)
        val bottom = shelf * (row + 1) - PLANK_HEIGHT.toPx()
        val placed = PlacedSpine(spine, Rect(x, bottom - height, x + width, bottom))
        x += width + gap
        placed to row
    }
}
