package com.clementagil.somedayshelf.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One stacked bar: [bottom] (e.g. reading) under [top] (e.g. listening), in any unit. */
data class StackedValue(val label: String, val bottom: Float, val top: Float)

/**
 * Hand-rolled animated stacked bar chart (CLAUDE.md stack: no chart library). Bars grow from zero
 * whenever [animationKey] changes. [description] is read by TalkBack instead of the drawing.
 */
@Composable
fun StackedBarChart(
    values: List<StackedValue>,
    bottomColor: Color,
    topColor: Color,
    description: String,
    animationKey: Any,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(animationKey) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 700))
    }
    val max = values.maxOfOrNull { it.bottom + it.top }?.takeIf { it > 0f } ?: 1f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(chartHeight)) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val barWidth = (slot * 0.6f).coerceAtMost(48.dp.toPx())
            val radius = CornerRadius(4.dp.toPx())
            values.forEachIndexed { i, value ->
                val x = i * slot + (slot - barWidth) / 2
                // A faint track keeps empty days visible.
                drawRoundRect(trackColor, Offset(x, size.height - 2.dp.toPx()), Size(barWidth, 2.dp.toPx()), radius)
                val bottomH = size.height * (value.bottom / max) * progress.value
                val topH = size.height * (value.top / max) * progress.value
                if (bottomH > 0f) drawRoundRect(bottomColor, Offset(x, size.height - bottomH), Size(barWidth, bottomH), radius)
                if (topH > 0f) drawRoundRect(topColor, Offset(x, size.height - bottomH - topH), Size(barWidth, topH), radius)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            values.forEach {
                Text(
                    it.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
