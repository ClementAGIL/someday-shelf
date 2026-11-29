package com.clementagil.somedayshelf.recap

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecapHistoryDestination(
    onBack: () -> Unit,
    onOpen: (RecapPeriod) -> Unit,
    viewModel: RecapHistoryViewModel = hiltViewModel(),
) {
    val periods by viewModel.periods.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recaps_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        val list = periods ?: return@Scaffold
        if (list.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.recaps_empty),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding)) {
            items(list, key = { "${it.type}-${it.start}" }) { period ->
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
                    supportingContent = {
                        Text(
                            stringResource(
                                when (period.type) {
                                    RecapType.WEEK -> R.string.stats_week
                                    RecapType.MONTH -> R.string.stats_month
                                    RecapType.YEAR -> R.string.stats_year
                                },
                            ),
                        )
                    },
                    modifier = Modifier.clickable { onOpen(period) },
                ) { Text(recapPeriodLabel(period, locale)) }
            }
        }
    }
}
