package com.clementagil.somedayshelf.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.ui.components.StackedBarChart
import com.clementagil.somedayshelf.ui.components.StackedValue
import com.clementagil.somedayshelf.ui.components.durationText
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsDestination(onOpenRecaps: () -> Unit, viewModel: StatsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_stats)) },
                actions = {
                    IconButton(onClick = onOpenRecaps) { Icon(Icons.Outlined.AutoAwesome, stringResource(R.string.recaps_title)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                StatsPeriod.entries.forEachIndexed { index, period ->
                    SegmentedButton(
                        selected = state.period == period,
                        onClick = { viewModel.selectPeriod(period) },
                        shape = SegmentedButtonDefaults.itemShape(index, StatsPeriod.entries.size),
                    ) { Text(stringResource(period.labelRes()), maxLines = 1) }
                }
            }

            val summary = state.summary ?: return@Column
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::previous, enabled = state.canGoBack) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.stats_previous))
                }
                Text(
                    periodLabel(state.period, summary.range, locale),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = viewModel::next, enabled = state.canGoForward) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.stats_next))
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(stringResource(R.string.stats_time_with_books), style = MaterialTheme.typography.labelLarge)
                    Text(durationText(summary.totalMs), style = MaterialTheme.typography.displaySmall)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Metric(stringResource(R.string.stats_reading), durationText(summary.readingMs))
                        Metric(stringResource(R.string.stats_listening), durationText(summary.listeningMs))
                        Metric(stringResource(R.string.stats_pages), summary.pagesRead.toString())
                    }
                }
            }

            val goal = state.weeklyGoalMinutes
            if (state.period == StatsPeriod.WEEK && goal != null) WeeklyGoalCard(summary.totalMs, goal)

            val readingColor = MaterialTheme.colorScheme.primary
            val listeningColor = MaterialTheme.colorScheme.secondary
            StackedBarChart(
                values = summary.bars.map { bar ->
                    StackedValue(barLabel(state.period, bar, locale), bar.readingMs / 60_000f, bar.listeningMs / 60_000f)
                },
                bottomColor = readingColor,
                topColor = listeningColor,
                description = stringResource(R.string.stats_chart_description, periodLabel(state.period, summary.range, locale)),
                animationKey = state.period to state.offset,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(readingColor, stringResource(R.string.stats_reading))
                Legend(listeningColor, stringResource(R.string.stats_listening))
            }
            if (summary.totalMs == 0L) {
                Text(
                    stringResource(R.string.stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WeeklyGoalCard(totalMs: Long, goalMinutes: Int) {
    val goalMs = goalMinutes * 60_000L
    val fraction = (totalMs.toFloat() / goalMs).coerceIn(0f, 1f)
    val reached = totalMs >= goalMs
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(
                stringResource(if (reached) R.string.stats_goal_reached else R.string.stats_goal_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                stringResource(R.string.stats_goal_progress, durationText(totalMs), durationText(goalMs)),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp),
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun StatsPeriod.labelRes() = when (this) {
    StatsPeriod.WEEK -> R.string.stats_week
    StatsPeriod.MONTH -> R.string.stats_month
    StatsPeriod.YEAR -> R.string.stats_year
    StatsPeriod.ALL_TIME -> R.string.stats_all_time
}

@Composable
private fun periodLabel(period: StatsPeriod, range: DateRange, locale: Locale): String = when (period) {
    StatsPeriod.WEEK -> {
        val fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        "${range.start.format(fmt)} – ${range.endExclusive.minusDays(1).format(fmt)}"
    }
    StatsPeriod.MONTH -> range.start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
    StatsPeriod.YEAR -> range.start.year.toString()
    StatsPeriod.ALL_TIME -> stringResource(R.string.stats_all_time)
}

private fun barLabel(period: StatsPeriod, bar: StatsBar, locale: Locale): String = when (period) {
    StatsPeriod.WEEK -> bar.range.start.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
    StatsPeriod.MONTH -> "${bar.range.start.dayOfMonth}–${bar.range.endExclusive.minusDays(1).dayOfMonth}"
    StatsPeriod.YEAR -> bar.range.start.month.getDisplayName(TextStyle.NARROW, locale)
    StatsPeriod.ALL_TIME -> bar.range.start.year.toString()
}
