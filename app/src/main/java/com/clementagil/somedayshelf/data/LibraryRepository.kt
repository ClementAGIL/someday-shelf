package com.clementagil.somedayshelf.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.clementagil.somedayshelf.core.database.SomedayShelfDatabase
import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.dao.AudiobookListened
import com.clementagil.somedayshelf.core.database.dao.BookDao
import com.clementagil.somedayshelf.core.database.dao.LibraryFolderDao
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.database.entity.LibraryFolderEntity
import com.clementagil.somedayshelf.core.di.IoDispatcher
import com.clementagil.somedayshelf.core.model.ReadingStatus
import com.clementagil.somedayshelf.library.metadata.CoverStore
import com.clementagil.somedayshelf.library.scan.LibraryScanWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class LibraryFolder(
    val id: Long,
    val displayName: String,
    val lastScannedAt: Long?,
    /** False when the persisted SAF permission was revoked; the user must pick the folder again. */
    val hasAccess: Boolean,
)

sealed interface AddFolderResult {
    data object Added : AddFolderResult
    /** The folder was already in the library; its access was refreshed (e.g. after being revoked). */
    data object Reconnected : AddFolderResult
    /** The folder is inside, or contains, a folder already in the library. */
    data object Overlapping : AddFolderResult
}

@Singleton
class LibraryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: SomedayShelfDatabase,
    private val folderDao: LibraryFolderDao,
    private val bookDao: BookDao,
    private val audiobookDao: AudiobookDao,
    private val coverStore: CoverStore,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    private val workManager get() = WorkManager.getInstance(context)

    val books: Flow<List<BookEntity>> = bookDao.observeAll()
    val audiobooks: Flow<List<AudiobookEntity>> = audiobookDao.observeAll()
    val audiobookListened: Flow<List<AudiobookListened>> = audiobookDao.observeListened()

    val isScanning: Flow<Boolean> = workManager
        .getWorkInfosForUniqueWorkFlow(LibraryScanWorker.UNIQUE_NAME)
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } }
        .distinctUntilChanged()

    /** Persisted permissions are not observable, so access is re-evaluated on every DB emission. */
    val folders: Flow<List<LibraryFolder>> = folderDao.observeAll().map { list ->
        val granted = grantedTreeUris()
        list.map { LibraryFolder(it.id, it.displayName, it.lastScannedAt, hasAccess = it.treeUri in granted) }
    }

    suspend fun addFolder(treeUri: Uri): AddFolderResult = withContext(io) {
        val resolver = context.contentResolver
        resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)

        val uriString = treeUri.toString()
        val existing = folderDao.getAll()
        if (existing.any { it.treeUri == uriString }) {
            requestScan(replaceRunning = true)
            return@withContext AddFolderResult.Reconnected
        }
        if (existing.any { overlaps(it.treeUri, treeUri) }) {
            resolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return@withContext AddFolderResult.Overlapping
        }
        folderDao.insert(
            LibraryFolderEntity(
                treeUri = uriString,
                displayName = queryTreeName(treeUri),
                addedAt = System.currentTimeMillis(),
            ),
        )
        requestScan(replaceRunning = true)
        AddFolderResult.Added
    }

    /** Removes the folder and its items. Reading sessions are kept, so stats are unaffected. */
    suspend fun removeFolder(folderId: Long) = withContext(io) {
        // Stop a running scan first so it cannot insert rows for the folder being deleted.
        workManager.cancelUniqueWork(LibraryScanWorker.UNIQUE_NAME)
        val folder = folderDao.getAll().firstOrNull { it.id == folderId } ?: return@withContext
        val covers = bookDao.getForFolder(folderId).map { it.coverPath } +
            audiobookDao.getForFolder(folderId).map { it.coverPath }
        database.withTransaction {
            bookDao.deleteForFolder(folderId)
            audiobookDao.deleteForFolder(folderId)
            folderDao.delete(folderId)
        }
        coverStore.delete(covers)
        val uri = folder.treeUri.toUri()
        if (folder.treeUri in grantedTreeUris()) {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Resume the scan cancelled above for the remaining folders.
        if (folderDao.getAll().isNotEmpty()) requestScan(replaceRunning = true)
    }

    /** Manual shelf change. Finishing stamps [BookEntity.finishedAt]; any other status clears it. */
    suspend fun setBookStatus(id: Long, status: ReadingStatus) = withContext(io) {
        bookDao.setStatus(id, status, finishedAtFor(status))
    }

    suspend fun setAudiobookStatus(id: Long, status: ReadingStatus) = withContext(io) {
        audiobookDao.setStatus(id, status, finishedAtFor(status))
    }

    /**
     * Removes an item whose file has disappeared. Present files are not removable individually: the next
     * scan would add them back (remove the file or its folder instead). Reading sessions are kept.
     */
    suspend fun removeMissingBook(id: Long) = withContext(io) {
        val book = bookDao.getById(id)?.takeIf { it.isMissing } ?: return@withContext
        bookDao.delete(id)
        coverStore.delete(listOf(book.coverPath))
    }

    suspend fun removeMissingAudiobook(id: Long) = withContext(io) {
        val audiobook = audiobookDao.getById(id)?.takeIf { it.isMissing } ?: return@withContext
        audiobookDao.delete(id)
        coverStore.delete(listOf(audiobook.coverPath))
    }

    private fun finishedAtFor(status: ReadingStatus) =
        if (status == ReadingStatus.FINISHED) System.currentTimeMillis() else null

    /**
     * @param replaceRunning true for user actions (restart a running scan to include new folders),
     * false for opportunistic scans (keep an already queued or running one).
     */
    fun requestScan(replaceRunning: Boolean) {
        workManager.enqueueUniqueWork(
            LibraryScanWorker.UNIQUE_NAME,
            if (replaceRunning) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<LibraryScanWorker>().build(),
        )
    }

    private fun grantedTreeUris(): Set<String> = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission }
        .map { it.uri.toString() }
        .toSet()

    private fun queryTreeName(treeUri: Uri): String {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val name = runCatching {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        return name ?: docId.substringAfterLast(':').substringAfterLast('/').ifEmpty { docId }
    }

    private companion object {
        /**
         * Two trees overlap when one is an ancestor of the other on the same provider. Document IDs of
         * the external-storage provider look like "primary:Books/Fantasy" ("primary:" for the root).
         */
        fun overlaps(existingTreeUri: String, candidate: Uri): Boolean {
            val existing = existingTreeUri.toUri()
            if (existing.authority != candidate.authority) return false
            val a = DocumentsContract.getTreeDocumentId(existing)
            val b = DocumentsContract.getTreeDocumentId(candidate)
            return a == b || isAncestor(a, b) || isAncestor(b, a)
        }

        private fun isAncestor(ancestor: String, descendant: String): Boolean {
            val prefix = if (ancestor.endsWith(':') || ancestor.endsWith('/')) ancestor else "$ancestor/"
            return descendant.startsWith(prefix)
        }
    }
}
