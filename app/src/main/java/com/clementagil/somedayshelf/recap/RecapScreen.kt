package com.clementagil.somedayshelf.recap

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.reader.common.ReaderLoading
import com.clementagil.somedayshelf.ui.components.StackedBarChart
import com.clementagil.somedayshelf.ui.components.StackedValue
import com.clementagil.somedayshelf.ui.components.durationText
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

private const val SLIDE_COUNT = 6

@Composable
fun RecapDestination(onClose: () -> Unit, viewModel: RecapViewModel = hiltViewModel()) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val current = content ?: return ReaderLoading()
    val pagerState = rememberPagerState { SLIDE_COUNT }
    val colors = MaterialTheme.colorScheme
    LightSystemBarIcons()

    Box(Modifier.fillMaxSize().background(colors.primary).safeDrawingPadding()) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val visible = pagerState.settledPage == page
            Column(
                Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 72.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (page) {
                    0 -> IntroSlide(current)
                    1 -> TimeSlide(current, visible)
                    2 -> PagesSlide(current.recap, visible)
                    3 -> StreakSlide(current, visible)
                    4 -> PersonalitySlide(current.recap.personality)
                    else -> ClosingSlide(current, visible, onClose)
                }
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Icon(Icons.Filled.Close, stringResource(R.string.recap_close), tint = colors.onPrimary)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(SLIDE_COUNT) { i ->
                Box(
                    Modifier.size(8.dp).background(
                        if (i == pagerState.currentPage) colors.onPrimary else colors.onPrimary.copy(alpha = 0.35f),
                        CircleShape,
                    ),
                )
            }
        }
    }
}

/** The recap is always drawn on the dark primary colour: force light bar icons, restore them on exit. */
@Composable
private fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val wasLight = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = wasLight }
    }
}

/** Counts from 0 to [target] when [play] becomes true (the slide is on screen). */
@Composable
private fun animatedCount(target: Long, play: Boolean): Long {
    val value = remember(target) { Animatable(0f) }
    LaunchedEffect(play, target) {
        if (play) value.animateTo(target.toFloat(), tween(durationMillis = 1_200, easing = FastOutSlowInEasing))
    }
    return value.value.toLong()
}

@Composable
private fun Big(text: String) = Text(
    text,
    style = MaterialTheme.typography.displayMedium,
    color = MaterialTheme.colorScheme.onPrimary,
    textAlign = TextAlign.Center,
)

@Composable
private fun Title(text: String) = Text(
    text,
    style = MaterialTheme.typography.headlineSmall,
    color = MaterialTheme.colorScheme.onPrimary,
    textAlign = TextAlign.Center,
)

@Composable
private fun Body(text: String, alpha: Float = 1f) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = alpha),
    textAlign = TextAlign.Center,
    modifier = Modifier.padding(top = 16.dp),
)

@Composable
private fun IntroSlide(content: RecapContent) {
    val locale = LocalConfiguration.current.locales[0]
    Title(
        stringResource(
            when (content.recap.period.type) {
                RecapType.WEEK -> R.string.recap_title_week
                RecapType.MONTH -> R.string.recap_title_month
                RecapType.YEAR -> R.string.recap_title_year
            },
        ),
    )
    Spacer(Modifier.height(16.dp))
    Big(recapPeriodLabel(content.recap.period, locale))
    content.comeback?.let { Body(it) }
    Body(stringResource(R.string.recap_swipe_hint), alpha = 0.7f)
}

@Composable
private fun TimeSlide(content: RecapContent, visible: Boolean) {
    val recap = content.recap
    Title(stringResource(R.string.stats_time_with_books))
    Spacer(Modifier.height(16.dp))
    Big(durationText(animatedCount(recap.totalMs, visible)))
    Body(stringResource(R.string.recap_split, durationText(recap.readingMs), durationText(recap.listeningMs)))
    content.goalPercent?.let { Body(stringResource(R.string.recap_goal, it)) }
    Body(content.comparison)
    Body(stringResource(R.string.recap_fun_baseline), alpha = 0.7f)
}

@Composable
private fun PagesSlide(recap: Recap, visible: Boolean) {
    Big(animatedCount(recap.pagesRead.toLong(), visible).toString())
    Title(pluralStringResource(R.plurals.recap_pages_read, recap.pagesRead))
    Spacer(Modifier.height(32.dp))
    Big(animatedCount(recap.booksFinished.toLong(), visible).toString())
    Title(pluralStringResource(R.plurals.recap_books_finished, recap.booksFinished))
}

@Composable
private fun StreakSlide(content: RecapContent, visible: Boolean) {
    val days = content.recap.longestStreakDays
    Title(stringResource(R.string.recap_streak_title))
    Spacer(Modifier.height(16.dp))
    Big(animatedCount(days.toLong(), visible).toString())
    Title(pluralStringResource(R.plurals.recap_days, days))
    Body(content.streak)
}

@Composable
private fun PersonalitySlide(personality: ReadingPersonality) {
    val (name, description) = when (personality) {
        ReadingPersonality.BINGE_READER -> R.string.personality_binge to R.string.personality_binge_description
        ReadingPersonality.NIGHT_OWL -> R.string.personality_night_owl to R.string.personality_night_owl_description
        ReadingPersonality.EARLY_BIRD -> R.string.personality_early_bird to R.string.personality_early_bird_description
        ReadingPersonality.WEEKEND_READER -> R.string.personality_weekend to R.string.personality_weekend_description
        ReadingPersonality.STEADY_READER -> R.string.personality_steady to R.string.personality_steady_description
        ReadingPersonality.EXPLORER -> R.string.personality_explorer to R.string.personality_explorer_description
    }
    Title(stringResource(R.string.recap_personality_title))
    Spacer(Modifier.height(16.dp))
    Big(stringResource(name))
    Body(stringResource(description))
}

@Composable
private fun ClosingSlide(content: RecapContent, visible: Boolean, onClose: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    StackedBarChart(
        values = content.recap.bars.map { bar ->
            StackedValue(barLabel(content.recap.period.type, bar.range.start, locale), bar.readingMs / 60_000f, bar.listeningMs / 60_000f)
        },
        bottomColor = onPrimary,
        topColor = MaterialTheme.colorScheme.secondaryContainer,
        description = stringResource(R.string.stats_chart_description, recapPeriodLabel(content.recap.period, locale)),
        animationKey = visible,
        modifier = Modifier.fillMaxWidth(),
        labelColor = onPrimary.copy(alpha = 0.8f),
    )
    Body(content.closing)
    Spacer(Modifier.height(24.dp))
    Button(
        onClick = onClose,
        colors = ButtonDefaults.buttonColors(containerColor = onPrimary, contentColor = MaterialTheme.colorScheme.primary),
    ) { Text(stringResource(R.string.recap_done)) }
}

private fun barLabel(type: RecapType, start: java.time.LocalDate, locale: Locale): String = when (type) {
    RecapType.WEEK -> start.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
    RecapType.MONTH -> start.dayOfMonth.toString()
    RecapType.YEAR -> start.month.getDisplayName(TextStyle.NARROW, locale)
}

/** "Nov 23 – Nov 29, 2026", "November 2026" or "2026". */
fun recapPeriodLabel(period: RecapPeriod, locale: Locale): String = when (period.type) {
    RecapType.WEEK -> {
        val fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        "${period.start.format(fmt)} – ${period.range.endExclusive.minusDays(1).format(fmt)}"
    }
    RecapType.MONTH -> period.start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
    RecapType.YEAR -> period.start.year.toString()
}
