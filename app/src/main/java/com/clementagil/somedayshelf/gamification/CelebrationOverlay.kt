package com.clementagil.somedayshelf.gamification

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.ui.components.BookCover
import com.clementagil.somedayshelf.ui.components.bindingColorFor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private val Gold = Color(0xFFF8BC2C)
private val GoldLight = Color(0xFFFFF1B8)
private val GoldDeep = Color(0xFFB7791F)
private val MedalInk = Color(0xFF6B4100)
private val Paper = Color(0xFFFBF6EA)
private val Ink = Color(0xFFCFC6B4)
private val Plank = Color(0xFFF8BC2C)
private val PlankShadow = Color(0xFFC98F12)
private val SpineText = Color(0xFFF3E3C7)
private val Scrim = Color(0xFF0B0A12)
private val ConfettiColors = listOf(
    Color(0xFFF4C542), Color(0xFFE85D75), Color(0xFF4FC3F7), Color(0xFF81C784), Color(0xFFBA68C8), Color(0xFFFF8A65),
)

/**
 * Full-screen moment for a finished book or a new badge. Everything is driven by one frame clock
 * (seconds since the celebration appeared) read in draw/layer lambdas, so frames redraw without
 * recomposing. Tap anywhere or press Back to continue.
 */
@Composable
fun CelebrationOverlay(celebration: Celebration?, onDismiss: (Celebration) -> Unit, onOpenShelf: () -> Unit) {
    val current = celebration ?: return
    key(current) {
        BackHandler { onDismiss(current) }
        val clock = rememberClock()
        val time = { clock.value }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Scrim.copy(alpha = 0.95f * easeOutCubic(phase(time(), 0f, 0.3f)))) }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(R.string.celebration_continue),
                ) { onDismiss(current) },
        ) {
            when (current) {
                is Celebration.BadgeUnlocked -> BadgeMoment(current.badge, time)
                is Celebration.BookFinished -> BookMoment(current.book, time) {
                    onDismiss(current)
                    onOpenShelf()
                }
            }
        }
    }
}

@Composable
private fun rememberClock(): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1_000_000_000f }
    }
    return time
}

// ---------------------------------------------------------------------------------------------
// Badge: a gold medal flips in over rotating light rays, a shockwave, sparkles and confetti.
// ---------------------------------------------------------------------------------------------

private const val MEDAL_IN = 0.15f
private const val MEDAL_LANDS = 0.9f

@Composable
private fun BoxScope.BadgeMoment(badge: Badge, time: () -> Float) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(badge) {
        delay((MEDAL_LANDS * 1000).toLong())
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Confetti(time, startAt = MEDAL_LANDS - 0.1f, origin = Offset(0.5f, 0.36f), count = 120, seed = badge.ordinal)
    Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { drawBadgeBackdrop(time()) }
            Medal(badge, time)
        }
        Text(
            stringResource(R.string.celebration_badge),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp, fontWeight = FontWeight.Bold),
            color = Gold,
            modifier = Modifier.reveal(time, 1.0f),
        )
        Text(
            stringResource(badge.title),
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).reveal(time, 1.15f),
        )
        Text(
            stringResource(badge.description),
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).reveal(time, 1.3f),
        )
        TapHint(time, at = 2.2f)
    }
}

@Composable
private fun Medal(badge: Badge, time: () -> Float) {
    Box(
        Modifier
            .size(136.dp)
            .graphicsLayer {
                val t = time()
                val scale = easeOutBack(phase(t, MEDAL_IN, MEDAL_LANDS - MEDAL_IN))
                scaleX = scale
                scaleY = scale
                // Two full coin flips that slow down and stop face up.
                rotationY = (1f - easeOutCubic(phase(t, MEDAL_IN, MEDAL_LANDS + 0.2f - MEDAL_IN))) * 720f
                cameraDistance = 14f * density
            }
            .drawWithContent {
                drawMedal()
                drawContent()
                drawShine(phase(time(), MEDAL_LANDS + 0.35f, 0.7f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(badge.icon, contentDescription = null, tint = MedalInk, modifier = Modifier.size(64.dp))
    }
}

private fun DrawScope.drawMedal() {
    val r = size.minDimension / 2
    drawCircle(Brush.radialGradient(listOf(GoldLight, Gold, GoldDeep), center = center - Offset(r * 0.3f, r * 0.3f), radius = r * 1.6f), r)
    drawCircle(GoldDeep, r * 0.97f, style = Stroke(width = r * 0.06f))
    drawCircle(GoldLight.copy(alpha = 0.7f), r * 0.80f, style = Stroke(width = r * 0.025f))
}

/** A diagonal glint sweeping once across the medal. */
private fun DrawScope.drawShine(progress: Float) {
    if (progress <= 0f || progress >= 1f) return
    val r = size.minDimension / 2
    val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
    clipPath(circle) {
        val x = -size.width + progress * size.width * 3
        rotate(25f) {
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.65f), Color.Transparent),
                    startX = x,
                    endX = x + size.width * 0.5f,
                ),
                topLeft = Offset(-size.width, -size.height),
                size = Size(size.width * 3, size.height * 3),
            )
        }
    }
}

private fun DrawScope.drawBadgeBackdrop(t: Float) {
    // Soft halo and slowly turning rays.
    val appear = easeOutCubic(phase(t, MEDAL_IN + 0.2f, 0.7f))
    if (appear > 0f) {
        val radius = size.minDimension / 2 * appear
        drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.45f), Color.Transparent), center, radius.coerceAtLeast(1f)), radius)
        rotate(t * 16f) { drawRays(radius, rays = 14) }
    }
    // Shockwave when the medal lands.
    val wave = phase(t, MEDAL_LANDS - 0.1f, 0.7f)
    if (wave > 0f && wave < 1f) {
        val start = 68.dp.toPx()
        drawCircle(
            GoldLight.copy(alpha = (1f - wave) * 0.9f),
            radius = start + easeOutCubic(wave) * 100.dp.toPx(),
            style = Stroke(width = (1f - wave) * 10.dp.toPx()),
        )
    }
    // Twinkling stars around the medal.
    val sparkle = phase(t, MEDAL_LANDS, 0.5f)
    if (sparkle > 0f) {
        repeat(8) { i ->
            val angle = (i * 45f + 22f) * PI.toFloat() / 180f
            val distance = (112 + (i % 3) * 14).dp.toPx()
            val twinkle = 0.5f + 0.5f * sin(t * 5f + i * 1.7f)
            drawStar(
                center + Offset(cos(angle) * distance, sin(angle) * distance),
                radius = (5 + (i % 2) * 4).dp.toPx() * (0.6f + 0.4f * twinkle),
                color = GoldLight.copy(alpha = sparkle * twinkle),
            )
        }
    }
}

private fun DrawScope.drawRays(radius: Float, rays: Int) {
    val brush = Brush.radialGradient(listOf(Gold.copy(alpha = 0.55f), Color.Transparent), center, radius.coerceAtLeast(1f))
    val half = (PI / rays / 2).toFloat()
    repeat(rays) { i ->
        val a = (2 * PI * i / rays).toFloat()
        val path = Path().apply {
            moveTo(center.x, center.y)
            lineTo(center.x + radius * cos(a - half), center.y + radius * sin(a - half))
            lineTo(center.x + radius * cos(a + half), center.y + radius * sin(a + half))
            close()
        }
        drawPath(path, brush)
    }
}

/** A four-point sparkle. */
private fun DrawScope.drawStar(at: Offset, radius: Float, color: Color) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(at.x, at.y - radius)
        lineTo(at.x + inner, at.y - inner)
        lineTo(at.x + radius, at.y)
        lineTo(at.x + inner, at.y + inner)
        lineTo(at.x, at.y + radius)
        lineTo(at.x - inner, at.y + inner)
        lineTo(at.x - radius, at.y)
        lineTo(at.x - inner, at.y - inner)
        close()
    }
    drawPath(path, color)
}

// ---------------------------------------------------------------------------------------------
// Finished book: the open book closes, turns to show its spine and slides onto the shelf, next to
// the books finished before it.
// ---------------------------------------------------------------------------------------------

private val PageW = 104.dp
private val PageH = 150.dp
private val StageW = 320.dp
private val StageH = 340.dp
private val BookTop = 24.dp
private val PlankTop = 304.dp
private val PlankH = 12.dp
private val SpineW = 30.dp

/** Timeline in seconds. */
private const val BOOK_IN = 0.15f
private const val CLOSE_AT = 0.75f
private const val CLOSE_FOR = 0.8f
private const val SLIDE_AT = 1.6f
private const val TURN_AT = 2.05f
private const val TURN_FOR = 0.5f
private const val FLY_AT = 2.65f
private const val FLY_FOR = 0.85f
private const val LANDS = FLY_AT + FLY_FOR

@Composable
private fun BoxScope.BookMoment(book: FinishedBook, time: () -> Float, onOpenShelf: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(book.key) {
        delay((LANDS * 1000).toLong())
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Confetti(time, startAt = LANDS - 0.05f, origin = Offset(0.5f, 0.55f), count = 90, seed = book.key.hashCode())
    Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(if (book.isAudio) R.string.celebration_audiobook_finished else R.string.celebration_book_finished),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp, fontWeight = FontWeight.Bold),
            color = Gold,
            modifier = Modifier.reveal(time, 0.1f),
        )
        Text(
            book.title,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).reveal(time, 0.25f),
        )
        BookStage(book, time)
        Text(
            stringResource(R.string.celebration_added_to_shelf),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.reveal(time, LANDS + 0.1f),
        )
        Surface(
            shape = CircleShape,
            color = Gold,
            modifier = Modifier.padding(top = 12.dp).reveal(time, LANDS + 0.25f, rise = 36.dp),
        ) {
            Text(
                stringResource(R.string.celebration_xp, GamificationEngine.FINISHED_BOOK_BONUS_XP),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MedalInk,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        FilledTonalButton(onClick = onOpenShelf, modifier = Modifier.padding(top = 20.dp).reveal(time, LANDS + 0.5f)) {
            Text(stringResource(R.string.celebration_see_shelf))
        }
        TapHint(time, at = LANDS + 1.0f)
    }
}

@Composable
private fun BookStage(book: FinishedBook, time: () -> Float) {
    val measurer = rememberTextMeasurer()
    val spineColor = bindingColorFor(book.title)
    val neighbours = remember(book) { book.shelfNeighbours.map { title -> Neighbour(title) } }
    Box(Modifier.size(StageW, StageH)) {
        // Glow behind the closed book.
        Canvas(Modifier.fillMaxSize()) {
            val t = time()
            val glow = phase(t, SLIDE_AT, 0.3f) * (1f - phase(t, TURN_AT + 0.2f, 0.4f))
            if (glow > 0f) {
                val c = Offset(size.width / 2, (BookTop + PageH / 2).toPx())
                val r = 130.dp.toPx()
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.5f * glow), Color.Transparent), c, r), r, c)
            }
        }
        // The open book: a right page that stays, and a left leaf (page on one side, cover on the
        // other) that swings over it around the spine.
        Box(
            Modifier
                .offset(x = StageW / 2 - PageW, y = BookTop)
                .size(PageW * 2, PageH)
                .graphicsLayer {
                    val t = time()
                    val appear = easeOutCubic(phase(t, BOOK_IN, 0.45f))
                    val slide = easeInOutCubic(phase(t, SLIDE_AT, 0.4f))
                    val pop = sin(PI.toFloat() * phase(t, SLIDE_AT + 0.15f, 0.35f)) * 0.08f
                    val turn = easeInCubic(phase(t, TURN_AT, TURN_FOR / 2))
                    alpha = if (turn >= 1f) 0f else appear
                    scaleX = (0.85f + 0.15f * appear) + pop
                    scaleY = scaleX
                    translationX = -PageW.toPx() / 2 * slide
                    // The closed book is the right half: turn around its own centre.
                    transformOrigin = TransformOrigin(0.75f, 0.5f)
                    rotationY = turn * 90f
                    cameraDistance = 16f * density
                },
        ) {
            Box(Modifier.offset(x = PageW).size(PageW, PageH)) { Page(rightPage = true) }
            Box(
                Modifier
                    .size(PageW, PageH)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        rotationY = -180f * easeInOutCubic(phase(time(), CLOSE_AT, CLOSE_FOR))
                        cameraDistance = 16f * density
                    },
            ) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (leafAngle(time()) < 90f) 1f else 0f }) { Page(rightPage = false) }
                BookCover(
                    book.title,
                    book.coverPath,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (leafAngle(time()) >= 90f) 1f else 0f
                            scaleX = -1f // seen from behind once the leaf has turned over
                        },
                )
            }
        }
        // Shelf, neighbours and the travelling spine.
        Canvas(Modifier.fillMaxSize()) {
            drawShelfScene(time(), book.title, spineColor, neighbours, measurer)
        }
    }
}

/** Degrees the left leaf has turned (0 = open, 180 = closed). */
private fun leafAngle(t: Float) = 180f * easeInOutCubic(phase(t, CLOSE_AT, CLOSE_FOR))

@Composable
private fun Page(rightPage: Boolean) {
    Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(3.dp)).background(Paper)) {
        val margin = 12.dp.toPx()
        val line = 3.dp.toPx()
        var y = 18.dp.toPx()
        var i = 0
        while (y < size.height - 14.dp.toPx()) {
            // Deterministic ragged line lengths; paragraph breaks every few lines.
            val ratio = if (i % 6 == 5) 0.45f else 0.78f + ((i * 37 + if (rightPage) 11 else 0) % 20) / 100f
            drawRoundRect(Ink, Offset(margin, y), Size((size.width - 2 * margin) * ratio, line), CornerRadius(line / 2))
            y += 9.dp.toPx()
            i++
        }
        // Shade towards the gutter.
        val gutter = 14.dp.toPx()
        val shade = listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent)
        if (rightPage) {
            drawRect(Brush.horizontalGradient(shade, startX = 0f, endX = gutter), size = Size(gutter, size.height))
        } else {
            drawRect(
                Brush.horizontalGradient(shade.reversed(), startX = size.width - gutter, endX = size.width),
                topLeft = Offset(size.width - gutter, 0f),
                size = Size(gutter, size.height),
            )
        }
    }
}

/** A book already on the shelf, with a stable size derived from its title. */
private class Neighbour(val title: String) {
    private val hash = abs(title.hashCode())
    val width: Dp = (18 + hash % 12).dp
    val height: Dp = (74 + (hash / 12) % 26).dp
    val color = bindingColorFor(title)
}

private fun DrawScope.drawShelfScene(
    t: Float,
    title: String,
    spineColor: Color,
    neighbours: List<Neighbour>,
    measurer: androidx.compose.ui.text.TextMeasurer,
) {
    val shelfAppear = easeOutCubic(phase(t, TURN_AT, 0.5f))
    if (shelfAppear <= 0f) return
    val plankTop = PlankTop.toPx()
    val gap = 3.dp.toPx()
    // Final size of the new spine: the flying spine scales uniformly from full size down to this.
    val landedScale = 96f / PageH.value
    val landedW = SpineW.toPx() * landedScale
    val rowWidth = neighbours.sumOf { (it.width.toPx() + gap).toDouble() }.toFloat() + landedW
    var x = (size.width - rowWidth) / 2

    // Plank.
    val plankAlpha = shelfAppear
    drawRect(Plank.copy(alpha = plankAlpha), Offset(size.width * 0.05f, plankTop), Size(size.width * 0.9f, PlankH.toPx()))
    drawRect(PlankShadow.copy(alpha = plankAlpha), Offset(size.width * 0.05f, plankTop + PlankH.toPx() * 0.7f), Size(size.width * 0.9f, PlankH.toPx() * 0.3f))

    // Neighbours rock a little when the new book lands.
    val landed = t - LANDS
    val wobble = if (landed > 0f) sin(landed * 22f) * exp(-landed * 5f) * 3f else 0f
    neighbours.forEachIndexed { i, n ->
        val w = n.width.toPx()
        val h = n.height.toPx()
        val pivot = Offset(x + w / 2, plankTop)
        // Books closest to the landing spot rock the most.
        rotate(wobble * (i + 1) / neighbours.size, pivot) {
            drawSpine(Offset(x, plankTop - h), Size(w, h), n.color.copy(alpha = shelfAppear), null)
        }
        x += w + gap
    }
    val targetCenter = Offset(x + landedW / 2, plankTop - PageH.toPx() * landedScale / 2)

    // The new spine: quarter-turns into view where the closed book was, then flies to its slot.
    val turnIn = easeOutCubic(phase(t, TURN_AT + TURN_FOR / 2, TURN_FOR / 2))
    if (turnIn <= 0f) return
    val fly = easeInOutCubic(phase(t, FLY_AT, FLY_FOR))
    val start = Offset(size.width / 2, (BookTop + PageH / 2).toPx())
    val arc = sin(PI.toFloat() * fly) * 48.dp.toPx()
    val position = Offset(lerp(start.x, targetCenter.x, fly), lerp(start.y, targetCenter.y, fly) - arc)
    val scale = lerp(1f, landedScale, fly)
    // A small squash as it lands.
    val squash = if (landed > 0f) 1f - sin(min(landed / 0.2f, 1f) * PI.toFloat()) * 0.06f else 1f
    val w = SpineW.toPx()
    val h = PageH.toPx()
    val label = measurer.measure(
        title,
        style = TextStyle(color = SpineText, fontSize = 12.sp, fontFamily = FontFamily.Serif),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = (h - 36.dp.toPx()).toInt().coerceAtLeast(1)),
    )
    withTransform({
        translate(position.x, position.y)
        scale(turnIn * scale, scale * squash, pivot = Offset.Zero)
    }) {
        drawSpine(Offset(-w / 2, -h / 2), Size(w, h), spineColor, label)
    }
    // A puff of dust on each side as it lands.
    if (landed in 0f..0.6f) {
        val p = landed / 0.6f
        val baseY = plankTop - 2.dp.toPx()
        repeat(3) { i ->
            val dx = (10 + i * 9).dp.toPx() * easeOutCubic(p)
            val r = (3 + i).dp.toPx() * (0.5f + p)
            val alpha = (1f - p) * 0.5f
            drawCircle(GoldLight.copy(alpha = alpha), r, Offset(targetCenter.x - landedW / 2 - dx, baseY - i * 3.dp.toPx()))
            drawCircle(GoldLight.copy(alpha = alpha), r, Offset(targetCenter.x + landedW / 2 + dx, baseY - i * 3.dp.toPx()))
        }
    }
}

private fun DrawScope.drawSpine(topLeft: Offset, size: Size, color: Color, label: androidx.compose.ui.text.TextLayoutResult?) {
    drawRoundRect(color, topLeft, size, CornerRadius(2.dp.toPx()))
    val band = 2.dp.toPx()
    val bandColor = SpineText.copy(alpha = 0.6f * color.alpha)
    drawRect(bandColor, Offset(topLeft.x, topLeft.y + 8.dp.toPx()), Size(size.width, band))
    drawRect(bandColor, Offset(topLeft.x, topLeft.y + size.height - 10.dp.toPx()), Size(size.width, band))
    if (label != null) {
        val c = Offset(topLeft.x + size.width / 2, topLeft.y + size.height / 2)
        rotate(-90f, pivot = c) {
            drawText(label, topLeft = Offset(c.x - label.size.width / 2f, c.y - label.size.height / 2f))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun TapHint(time: () -> Float, at: Float) {
    Spacer(Modifier.height(24.dp))
    Text(
        stringResource(R.string.celebration_tap_to_continue),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.reveal(time, at),
    )
}

/** Fades in and rises into place from [at] seconds. */
private fun Modifier.reveal(time: () -> Float, at: Float, rise: Dp = 20.dp): Modifier = graphicsLayer {
    val p = easeOutCubic(phase(time(), at, 0.45f))
    alpha = p
    translationY = (1f - p) * rise.toPx()
}

/** Confetti burst: analytic ballistic paths with air drag and flutter (no per-frame allocation). */
@Composable
private fun Confetti(time: () -> Float, startAt: Float, origin: Offset, count: Int, seed: Int) {
    val pieces = remember(seed) {
        val random = Random(seed)
        List(count) {
            ConfettiPiece(
                angle = (-90f + (random.nextFloat() - 0.5f) * 150f) * PI.toFloat() / 180f,
                speed = 500f + random.nextFloat() * 900f,
                spin = (random.nextFloat() - 0.5f) * 720f,
                flip = 4f + random.nextFloat() * 8f,
                wobble = 6f + random.nextFloat() * 14f,
                phase = random.nextFloat() * 6.28f,
                color = ConfettiColors[random.nextInt(ConfettiColors.size)],
                width = 6f + random.nextFloat() * 6f,
                height = 9f + random.nextFloat() * 8f,
                round = random.nextFloat() < 0.25f,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = time() - startAt
        if (t <= 0f || t > CONFETTI_LIFETIME) return@Canvas
        val o = Offset(size.width * origin.x, size.height * origin.y)
        val g = 900.dp.toPx()
        val k = 1.6f
        val e = (1f - exp(-k * t)) / k
        val fade = 1f - phase(t, CONFETTI_LIFETIME - 0.8f, 0.8f)
        pieces.forEach { p ->
            val v = p.speed.dp.toPx()
            val x = o.x + cos(p.angle) * v * e + p.wobble.dp.toPx() * sin(p.phase + t * 6f)
            val y = o.y + (sin(p.angle) * v + g / k) * e - g * t / k
            val color = p.color.copy(alpha = fade)
            if (p.round) {
                drawCircle(color, p.width.dp.toPx() / 2, Offset(x, y))
            } else {
                val w = p.width.dp.toPx()
                val h = p.height.dp.toPx() * abs(cos(p.phase + t * p.flip))
                rotate(p.spin * t, Offset(x, y)) { drawRect(color, Offset(x - w / 2, y - h / 2), Size(w, h)) }
            }
        }
    }
}

private class ConfettiPiece(
    val angle: Float,
    val speed: Float,
    val spin: Float,
    val flip: Float,
    val wobble: Float,
    val phase: Float,
    val color: Color,
    val width: Float,
    val height: Float,
    val round: Boolean,
)

private const val CONFETTI_LIFETIME = 4.5f

private fun phase(t: Float, start: Float, duration: Float): Float = ((t - start) / duration).coerceIn(0f, 1f)

private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

private fun easeOutCubic(x: Float): Float = 1f - (1f - x) * (1f - x) * (1f - x)

private fun easeInCubic(x: Float): Float = x * x * x

private fun easeInOutCubic(x: Float): Float =
    if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f

/** Overshoots a little before settling: things "pop" into place. */
private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}
