package com.clementagil.somedayshelf.ui.splash

import android.animation.ValueAnimator
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.ui.theme.BookCream
import com.clementagil.somedayshelf.ui.theme.Cobalt
import com.clementagil.somedayshelf.ui.theme.Sunflower
import kotlin.math.min

/** Multiplies every duration and delay: tune the overall pace in one place (docs/brand/SPLASH_SPEC.md). */
private const val SPEED = 1f

/** Last element (the title) ends at 3,320 ms; a short hold, then a fade into the app. */
private const val END_MS = 3_320f
private const val HOLD_MS = 200f
private const val FADE_MS = 250f

// Easings of the prototype. Declared before the keyframe tables below: top-level properties are
// initialised in file order.
private val default = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private val easeIn = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * "Shelf build, tossed badge" (docs/brand/SPLASH_SPEC.md): the shelf stretches out, three books drop in,
 * the third tips over, then the play badge is tossed in from the left, bounces once, rolls right
 * almost off the shelf and rolls back; the title fades in. Drawn in the icon's 512-unit space.
 * Tap to skip. With animations turned off in the system settings it is skipped altogether.
 */
@Composable
fun AnimatedSplash(onFinished: () -> Unit) {
    val finish by rememberUpdatedState(onFinished)
    if (!ValueAnimator.areAnimatorsEnabled()) {
        LaunchedEffect(Unit) { finish() }
        return
    }
    LightSystemBarIcons()
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            val ms = withFrameNanos { (it - start) / 1_000_000f } / SPEED
            clock.floatValue = ms
            if (ms >= END_MS + HOLD_MS + FADE_MS) break
        }
        finish()
    }
    val measurer = rememberTextMeasurer()
    val titleStyle = remember {
        TextStyle(
            color = BookCream,
            fontFamily = FontFamily(
                Font(
                    R.font.fraunces,
                    FontWeight.SemiBold,
                    variationSettings = FontVariation.Settings(FontVariation.weight(600), FontVariation.Setting("opsz", 30f)),
                ),
            ),
        )
    }
    val title = stringResource(R.string.app_name)
    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = title }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
    ) {
        val t = clock.floatValue
        val fade = 1f - easeOut.transform(phase(t, END_MS + HOLD_MS, FADE_MS))
        drawRect(Cobalt.copy(alpha = fade))
        if (fade <= 0f) return@Canvas

        // Prototype layout (360 x 760 phone): icon box 300 x 300 at y 200, title baseline at y 575.
        val k = min(size.width / 360f, size.height / 760f)
        val box = 300f * k
        val top = (size.height - 385f * k) / 2f
        val left = (size.width - box) / 2f
        withTransform({
            translate(left, top)
            scale(box / 512f, box / 512f, pivot = Offset.Zero)
            // Content transform of the icon: translate(256 256) scale(1.4) translate(-256 -268).
            translate(256f, 256f)
            scale(1.4f, 1.4f, pivot = Offset.Zero)
            translate(-256f, -268f)
        }) {
            drawIcon(t, fade)
        }

        val titleT = default.transform(phase(t, 2_800f, 520f))
        if (titleT > 0f) {
            val layout = measurer.measure(title, titleStyle.copy(fontSize = (30f * k).toSp()))
            val baseline = top + 375f * k
            drawText(
                layout,
                topLeft = Offset(
                    (size.width - layout.size.width) / 2f,
                    baseline - layout.firstBaseline + (1f - titleT) * 18f * k,
                ),
                alpha = titleT * fade,
            )
        }
    }
}

/**
 * Light status/navigation bar icons on the cobalt background. A SideEffect, because the app theme
 * sets the bar appearance in its own SideEffect, which runs first; the theme's values come back on exit.
 */
@Composable
private fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    SideEffect {
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(controller, lightTheme) {
        onDispose {
            controller.isAppearanceLightStatusBars = lightTheme
            controller.isAppearanceLightNavigationBars = lightTheme
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shapes, in the untransformed shape space of the icon
// ---------------------------------------------------------------------------------------------

private fun DrawScope.drawIcon(t: Float, alpha: Float) {
    val book = BookCream.copy(alpha = alpha)
    val accent = Sunflower.copy(alpha = alpha)
    val background = Cobalt.copy(alpha = alpha)

    // Shelf: stretches out from its centre.
    val shelfX = keyframes(phase(t, 0f, 500f), default, Key(0f, 0f), Key(0.75f, 1.04f), Key(1f, 1f))[0]
    if (shelfX > 0f) {
        translate(258f, 371f) {
            scale(shelfX, 1f, pivot = Offset.Zero) {
                drawRoundRect(accent, Offset(-128f, -11f), Size(256f, 22f), CornerRadius(2f))
            }
        }
    }

    // Books: drop in (pivot at the bottom); the third stays upright until it tips over.
    drawBook(t, 320f, Offset(176f, 356f), Offset(-26f, -160f), Size(52f, 160f), book, rotation = 0f)
    drawBook(t, 450f, Offset(238f, 356f), Offset(-28f, -200f), Size(56f, 200f), accent, rotation = 0f)
    val tip = keyframes(
        phase(t, 1_120f, 560f),
        LinearEasing,
        Key(0f, 0f, easing = easeIn),
        Key(0.55f, -15f),
        Key(0.8f, -10f),
        Key(1f, -12f),
    )[0]
    drawBook(t, 580f, Offset(305.3f, 356f), Offset(0f, -170f), Size(52f, 170f), book, rotation = tip)

    // Play badge: tossed in from the left, one bounce, rolls right, rolls back. Rotation = distance / radius.
    val p = phase(t, 1_250f, 2_000f)
    val (x, y, sx, sy) = keyframes(p, LinearEasing, *BADGE_PATH)
    val roll = keyframes(p, LinearEasing, *BADGE_ROLL)[0]
    translate(342f + x, 314f + y) {
        scale(sx, sy, pivot = Offset.Zero) {
            rotate(roll, pivot = Offset.Zero) {
                drawCircle(accent, radius = 42f, center = Offset.Zero)
                drawCircle(background, radius = 42f, center = Offset.Zero, style = Stroke(width = 8f))
                val triangle = Path().apply {
                    moveTo(-14f, -22f)
                    lineTo(-14f, 22f)
                    lineTo(22f, 0f)
                    close()
                }
                drawPath(triangle, background)
                drawPath(triangle, background, style = Stroke(width = 6f, join = StrokeJoin.Round))
            }
        }
    }
}

private fun DrawScope.drawBook(
    t: Float,
    startMs: Float,
    pivot: Offset,
    topLeft: Offset,
    size: Size,
    color: androidx.compose.ui.graphics.Color,
    rotation: Float,
) {
    val (dy, sx, sy) = keyframes(phase(t, startMs, 720f), LinearEasing, *DROP)
    translate(pivot.x, pivot.y + dy) {
        scale(sx, sy, pivot = Offset.Zero) {
            rotate(rotation, pivot = Offset.Zero) {
                drawRoundRect(color, topLeft, size, CornerRadius(3f))
            }
        }
    }
}

/** Drop: translateY, scaleX, scaleY. The fall accelerates, then a squash and a small rebound. */
private val DROP = arrayOf(
    Key(0f, -480f, 1f, 1f, easing = CubicBezierEasing(0.5f, 0f, 1f, 0.6f)),
    Key(0.55f, 0f, 1f, 1f),
    Key(0.70f, 0f, 1.10f, 0.86f),
    Key(0.85f, -14f, 0.96f, 1.04f),
    Key(1f, 0f, 1f, 1f),
)

/** Badge path: x, y, scaleX, scaleY (squash keys sit 5 units lower and are squashed). */
private val BADGE_PATH = badgeKeys { x, y, squash ->
    if (squash) floatArrayOf(x, y + 5f, 1.12f, 0.88f) else floatArrayOf(x, y, 1f, 1f)
}

/** Badge roll: rotation in degrees = x × 1.364 (distance over the 42-unit radius). */
private val BADGE_ROLL = badgeKeys { x, _, _ -> floatArrayOf(x * 1.364f) }

private fun badgeKeys(values: (x: Float, y: Float, squash: Boolean) -> FloatArray): Array<Key> = arrayOf(
    Key(0f, *values(-420f, -150f, false), easing = easeIn),
    Key(0.20f, *values(-185f, 0f, false), easing = easeOut),
    Key(0.24f, *values(-178f, 0f, true), easing = easeOut),
    Key(0.32f, *values(-156f, -42f, false), easing = easeIn),
    Key(0.40f, *values(-136f, 0f, false), easing = easeOut),
    Key(0.43f, *values(-130f, 0f, true), easing = easeInOut),
    Key(0.74f, *values(48f, 0f, false), easing = easeInOut),
    Key(0.88f, *values(-6f, 0f, false), easing = easeOut),
    Key(1f, *values(0f, 0f, false)),
)

// ---------------------------------------------------------------------------------------------
// Keyframe evaluation, matching the Web Animations prototype: an overall timing function on the
// progress, then per-segment easing between keyframes.
// ---------------------------------------------------------------------------------------------

private class Key(val offset: Float, vararg val values: Float, val easing: Easing = LinearEasing)


/** Progress (0..1) of an animation that starts at [startMs] and lasts [durationMs]; held at both ends. */
private fun phase(t: Float, startMs: Float, durationMs: Float) = ((t - startMs) / durationMs).coerceIn(0f, 1f)

private fun keyframes(progress: Float, overall: Easing, vararg keys: Key): FloatArray {
    val p = overall.transform(progress)
    val next = keys.indexOfFirst { it.offset >= p }.coerceAtLeast(1)
    val from = keys[next - 1]
    val to = keys[next]
    val span = to.offset - from.offset
    val local = if (span <= 0f) 1f else from.easing.transform(((p - from.offset) / span).coerceIn(0f, 1f))
    return FloatArray(from.values.size) { i -> from.values[i] + (to.values[i] - from.values[i]) * local }
}
