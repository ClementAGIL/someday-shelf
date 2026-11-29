package com.clementagil.somedayshelf.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import java.io.File

/** Muted cloth-binding colours for generated covers and bookshelf spines. */
val BindingColors = listOf(
    Color(0xFF2E4A3F), Color(0xFF6B3E2E), Color(0xFF3C4F6B), Color(0xFF7A4E5A),
    Color(0xFF5B5A2E), Color(0xFF2E5B5A), Color(0xFF4A3B5C), Color(0xFF8A5A1F),
)

/** Stable colour for a title, so the same book always gets the same generated cover. */
fun bindingColorFor(title: String): Color = BindingColors[Math.floorMod(title.hashCode(), BindingColors.size)]

/** A cover image, or a generated "cloth binding" with the title when the book has no cover. */
@Composable
fun BookCover(title: String, coverPath: String?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(modifier.clip(shape)) {
        if (coverPath != null) {
            SubcomposeAsyncImage(
                model = File(coverPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { GeneratedCover(title) },
                loading = { GeneratedCover(title) },
            )
        } else {
            GeneratedCover(title)
        }
    }
}

@Composable
private fun GeneratedCover(title: String) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(bindingColorFor(title))
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Thumbnails are too narrow for a wrapped title: show its initial instead.
        val small = maxWidth < 64.dp
        Text(
            if (small) title.take(1).uppercase() else title,
            color = Color(0xFFF3E3C7),
            style = (if (small) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.labelLarge)
                .copy(fontFamily = FontFamily.Serif),
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
