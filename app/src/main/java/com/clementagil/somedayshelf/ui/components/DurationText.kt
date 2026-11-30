package com.clementagil.somedayshelf.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.clementagil.somedayshelf.R

/** "3 h 25 min" / "25 min" (rounded down to the minute); "< 1 min" for a few seconds, never a misleading "0 min". */
@Composable
fun durationText(ms: Long): String {
    if (ms in 1 until 60_000) return stringResource(R.string.duration_less_than_minute)
    val totalMinutes = (ms.coerceAtLeast(0) / 60_000).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes == 0 -> stringResource(R.string.duration_hours, hours)
        hours > 0 -> stringResource(R.string.duration_hours_minutes, hours, minutes)
        else -> stringResource(R.string.duration_minutes, minutes)
    }
}
