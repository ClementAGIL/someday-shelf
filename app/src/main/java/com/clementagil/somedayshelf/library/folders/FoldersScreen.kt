package com.clementagil.somedayshelf.library.folders

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.data.LibraryFolder

@Composable
fun FoldersDestination(onBack: () -> Unit, viewModel: FoldersViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LifecycleResumeEffect(Unit) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                FoldersMessage.ADDED -> R.string.folders_added
                FoldersMessage.RECONNECTED -> R.string.folders_reconnected
                FoldersMessage.OVERLAPPING -> R.string.folders_overlapping
                FoldersMessage.ERROR -> R.string.folders_error
            }
            snackbarHostState.showSnackbar(resources.getString(text))
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.addFolder(uri)
    }

    FoldersScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onAddFolder = { pickFolder.launch(null) },
        onRescan = viewModel::rescan,
        onRemove = viewModel::removeFolder,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoldersScreen(
    state: FoldersUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onAddFolder: () -> Unit,
    onRescan: () -> Unit,
    onRemove: (Long) -> Unit,
) {
    var pendingRemoval by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.folders_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.folders.isNotEmpty()) {
                        IconButton(onClick = onRescan, enabled = !state.isScanning) {
                            Icon(Icons.Outlined.Refresh, stringResource(R.string.folders_rescan))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddFolder,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.folders_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.isScanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.folders.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.folders_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(state.folders, key = { it.id }) { folder ->
                        FolderRow(folder, onRemove = { pendingRemoval = folder.id }, onReconnect = onAddFolder)
                    }
                }
            }
        }
    }

    pendingRemoval?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.folders_remove_title)) },
            text = { Text(stringResource(R.string.folders_remove_message)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(id)
                    pendingRemoval = null
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun FolderRow(folder: LibraryFolder, onRemove: () -> Unit, onReconnect: () -> Unit) {
    val supporting = when {
        !folder.hasAccess -> stringResource(R.string.folders_access_lost)
        folder.lastScannedAt == null -> stringResource(R.string.folders_never_scanned)
        System.currentTimeMillis() - folder.lastScannedAt < DateUtils.MINUTE_IN_MILLIS ->
            stringResource(R.string.folders_scanned_just_now)
        else -> stringResource(
            R.string.folders_last_scanned,
            DateUtils.getRelativeTimeSpanString(folder.lastScannedAt).toString(),
        )
    }
    ListItem(
        supportingContent = {
            Text(
                supporting,
                color = if (folder.hasAccess) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        },
        leadingContent = {
            Icon(
                if (folder.hasAccess) Icons.Outlined.Folder else Icons.Outlined.Warning,
                contentDescription = null,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!folder.hasAccess) {
                    TextButton(onClick = onReconnect) { Text(stringResource(R.string.folders_reconnect)) }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Delete, stringResource(R.string.action_remove))
                }
            }
        },
    ) { Text(folder.displayName) }
}
