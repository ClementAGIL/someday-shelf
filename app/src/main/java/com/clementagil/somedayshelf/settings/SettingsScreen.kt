package com.clementagil.somedayshelf.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.AppSettings
import com.clementagil.somedayshelf.core.model.ThemeMode
import com.clementagil.somedayshelf.ui.components.durationText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDestination(
    onManageFolders: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val permissionDenied = stringResource(R.string.settings_reminder_permission_denied)

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_settings)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionTitle(R.string.settings_appearance)
            Column(Modifier.selectableGroup()) {
                ThemeMode.entries.forEach { mode ->
                    RadioRow(
                        label = stringResource(
                            when (mode) {
                                ThemeMode.LIGHT -> R.string.settings_theme_light
                                ThemeMode.DARK -> R.string.settings_theme_dark
                                ThemeMode.SYSTEM -> R.string.settings_theme_system
                            },
                        ),
                        selected = settings?.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle(R.string.settings_language)
            Column(Modifier.selectableGroup()) {
                AppLanguage.entries.forEach { option ->
                    RadioRow(
                        label = when (option) {
                            AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
                            // Language names are shown in their own language so they are recognisable either way.
                            AppLanguage.ENGLISH -> "English"
                            AppLanguage.FRENCH -> "Français"
                        },
                        selected = language == option,
                        onClick = { viewModel.setLanguage(option) },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            settings?.let { current ->
                ReminderSettings(
                    settings = current,
                    onEnabledChange = viewModel::setReminderEnabled,
                    onTimeChange = viewModel::setReminderTime,
                    onDayToggle = viewModel::toggleReminderDay,
                    onSmartSuppressionChange = viewModel::setSmartSuppression,
                    onPermissionDenied = { scope.launch { snackbarHostState.showSnackbar(permissionDenied) } },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }

            SectionTitle(R.string.settings_weekly_goal)
            Text(
                stringResource(R.string.settings_weekly_goal_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf<Int?>(null) + AppSettings.WEEKLY_GOAL_PRESETS).forEach { minutes ->
                    FilterChip(
                        selected = settings?.weeklyGoalMinutes == minutes,
                        onClick = { viewModel.setWeeklyGoal(minutes) },
                        label = { Text(if (minutes == null) stringResource(R.string.settings_weekly_goal_off) else durationText(minutes * 60_000L)) },
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle(R.string.settings_audiobooks)
            ListItem(
                supportingContent = { Text(stringResource(R.string.settings_smart_rewind_description)) },
                trailingContent = { Switch(checked = settings?.smartRewind == true, onCheckedChange = null) },
                modifier = Modifier.clickable(enabled = settings != null) { viewModel.setSmartRewind(settings?.smartRewind != true) },
            ) { Text(stringResource(R.string.settings_smart_rewind)) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle(R.string.settings_library)
            ListItem(
                leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onManageFolders),
            ) { Text(stringResource(R.string.folders_title)) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            val context = LocalContext.current
            val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
            Text(
                stringResource(R.string.settings_version, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
fun SectionTitle(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) { Text(label) }
}
