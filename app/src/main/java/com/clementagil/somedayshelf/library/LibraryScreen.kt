package com.clementagil.somedayshelf.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clementagil.somedayshelf.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryDestination(onManageFolders: () -> Unit, viewModel: LibraryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_library)) },
                actions = {
                    IconButton(onClick = onManageFolders) {
                        Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.folders_title))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.isScanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.isLoaded && state.books.isEmpty() && state.audiobooks.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            stringResource(R.string.library_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = onManageFolders, modifier = Modifier.padding(top = 16.dp)) {
                            Text(stringResource(R.string.folders_add))
                        }
                    }
                }
            } else {
                LazyColumn {
                    items(state.books, key = { "b${it.id}" }) { book ->
                        ListItem(
                            supportingContent = { Text(listOfNotNull(book.author, book.format.name, book.totalPages?.let { "$it p." }).joinToString(" · ")) },
                            leadingContent = { Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null) },
                        ) { Text(book.title) }
                    }
                    items(state.audiobooks, key = { "a${it.id}" }) { audiobook ->
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Headphones, contentDescription = null) },
                        ) { Text(audiobook.title) }
                    }
                }
            }
        }
    }
}
