package com.clementagil.somedayshelf.gamification

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.ui.components.BookCover
import com.clementagil.somedayshelf.ui.components.durationText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A finished book as shown in its details sheet. */
data class SpineDetails(
    val spine: Spine,
    val coverPath: String?,
    /** Ebooks: pages (EPUB: positions, TXT: virtual pages). */
    val pages: Int?,
    /** Audiobooks: length of the recording. */
    val durationMs: Long?,
    val stats: BookStats,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookStatsSheet(details: SpineDetails, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val stats = details.stats
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(details.spine.title, details.coverPath, Modifier.width(64.dp).aspectRatio(2f / 3f))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(details.spine.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    details.spine.author?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        datesLine(stats, locale),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            val tiles = buildList {
                details.pages?.let { add(stringResource(R.string.book_stats_length) to pluralStringResource(R.plurals.book_stats_pages, it, it)) }
                details.durationMs?.takeIf { it > 0 }?.let { add(stringResource(R.string.book_stats_length) to durationText(it)) }
                stats.spanDays?.let { add(stringResource(R.string.book_stats_span) to pluralStringResource(R.plurals.book_stats_days, it, it)) }
                if (stats.sessions > 0) {
                    add(
                        stringResource(if (details.spine.isAudio) R.string.book_stats_time_listening else R.string.book_stats_time_reading) to
                            durationText(stats.totalMs),
                    )
                    add(stringResource(R.string.book_stats_sessions) to stats.sessions.toString())
                    add(stringResource(R.string.book_stats_average_session) to durationText(stats.averageSessionMs))
                    add(stringResource(R.string.book_stats_longest_session) to durationText(stats.longestSessionMs))
                    add(stringResource(R.string.book_stats_active_days) to stats.activeDays.toString())
                    stats.pagesPerHour?.let { add(stringResource(R.string.book_stats_speed) to stringResource(R.string.book_stats_pages_per_hour, it)) }
                }
            }
            tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (label, value) -> StatTile(label, value, Modifier.weight(1f)) }
                    if (row.size == 1) Column(Modifier.weight(1f)) {}
                }
            }
            if (stats.sessions == 0) {
                Text(
                    stringResource(R.string.book_stats_no_sessions),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Card(modifier.semantics(mergeDescendants = true) {}, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun datesLine(stats: BookStats, locale: Locale): String {
    val format = { ms: Long ->
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
    val started = stats.startedAt
    val finished = stats.finishedAt
    return when {
        started != null && finished != null -> stringResource(R.string.book_stats_dates, format(started), format(finished))
        finished != null -> stringResource(R.string.book_stats_finished_on, format(finished))
        else -> ""
    }
}
