package com.clementagil.somedayshelf.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.AppSettings
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** Daily reminder settings (CLAUDE.md decision 5). Weeks are shown Monday first (decision 12). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSettings(
    settings: AppSettings,
    onEnabledChange: (Boolean) -> Unit,
    onTimeChange: (minuteOfDay: Int) -> Unit,
    onDayToggle: (DayOfWeek) -> Unit,
    onSmartSuppressionChange: (Boolean) -> Unit,
    onPermissionDenied: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onEnabledChange(true) else onPermissionDenied()
    }
    fun enable() {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else onEnabledChange(true)
    }

    SectionTitle(R.string.settings_reminder)
    ListItem(
        supportingContent = { Text(stringResource(R.string.settings_reminder_description)) },
        trailingContent = {
            Switch(checked = settings.reminderEnabled, onCheckedChange = null)
        },
        modifier = Modifier.clickable { if (settings.reminderEnabled) onEnabledChange(false) else enable() },
    ) { Text(stringResource(R.string.settings_reminder_enable)) }

    if (!settings.reminderEnabled) return

    val time = LocalTime.of(settings.reminderMinuteOfDay / 60, settings.reminderMinuteOfDay % 60)
    ListItem(
        leadingContent = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
        supportingContent = { Text(time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))) },
        modifier = Modifier.clickable { showTimePicker = true },
    ) { Text(stringResource(R.string.settings_reminder_time)) }

    Text(
        stringResource(R.string.settings_reminder_days),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DayOfWeek.entries.forEach { day ->
            FilterChip(
                selected = day in settings.reminderDays,
                onClick = { onDayToggle(day) },
                label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
            )
        }
    }
    if (settings.reminderDays.isEmpty()) {
        Text(
            stringResource(R.string.settings_reminder_no_days),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }

    ListItem(
        supportingContent = { Text(stringResource(R.string.settings_reminder_smart_description)) },
        trailingContent = { Switch(checked = settings.reminderSmartSuppression, onCheckedChange = null) },
        modifier = Modifier.clickable { onSmartSuppressionChange(!settings.reminderSmartSuppression) },
    ) { Text(stringResource(R.string.settings_reminder_smart)) }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            initialHour = time.hour,
            initialMinute = time.minute,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    onTimeChange(state.hour * 60 + state.minute)
                    showTimePicker = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            text = { TimePicker(state = state) },
        )
    }
}
