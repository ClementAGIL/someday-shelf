package com.clementagil.somedayshelf.library.folders

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clementagil.somedayshelf.data.AddFolderResult
import com.clementagil.somedayshelf.data.LibraryFolder
import com.clementagil.somedayshelf.data.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FoldersUiState(
    val folders: List<LibraryFolder> = emptyList(),
    val isScanning: Boolean = false,
)

enum class FoldersMessage { ADDED, RECONNECTED, OVERLAPPING, ERROR }

@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val repository: LibraryRepository,
) : ViewModel() {

    /** Bumped on resume: SAF permissions can be revoked from system settings while we are paused. */
    private val accessRefresh = MutableStateFlow(0)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<FoldersUiState> = combine(
        accessRefresh.flatMapLatest { repository.folders },
        repository.isScanning,
    ) { folders, scanning -> FoldersUiState(folders, scanning) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FoldersUiState())

    private val _messages = Channel<FoldersMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun refreshAccess() {
        accessRefresh.value++
    }

    fun addFolder(treeUri: Uri) {
        viewModelScope.launch {
            val message = try {
                when (repository.addFolder(treeUri)) {
                    AddFolderResult.Added -> FoldersMessage.ADDED
                    AddFolderResult.Reconnected -> FoldersMessage.RECONNECTED
                    AddFolderResult.Overlapping -> FoldersMessage.OVERLAPPING
                }
            } catch (_: SecurityException) {
                FoldersMessage.ERROR
            }
            refreshAccess()
            _messages.send(message)
        }
    }

    fun removeFolder(id: Long) {
        viewModelScope.launch { repository.removeFolder(id) }
    }

    fun rescan() = repository.requestScan(replaceRunning = true)
}
