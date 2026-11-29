package com.clementagil.somedayshelf.library.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import javax.inject.Inject

/** A regular file found while walking a SAF tree. */
data class ScannedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val lastModified: Long,
    /** Document URI of the containing directory. */
    val parentUri: Uri,
    /** Display name of the containing directory. */
    val parentName: String,
    /** True when the file sits directly in the picked folder. */
    val isAtRoot: Boolean,
) {
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

/**
 * Recursively lists files in a SAF tree with raw [DocumentsContract] queries (an order of magnitude
 * faster than DocumentFile, which issues one query per property).
 */
class DocumentTreeWalker @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /**
     * @throws IOException if any directory cannot be listed. Callers must then NOT treat absent files
     * as deleted (the storage may simply be unmounted).
     */
    suspend fun walk(treeUri: Uri, rootName: String): List<ScannedFile> {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val files = mutableListOf<ScannedFile>()
        val pending = ArrayDeque<Pair<String, String>>().apply { add(rootId to rootName) }
        val visited = hashSetOf(rootId)

        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dirId, dirName) = pending.removeFirst()
            val dirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, dirId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
            val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
                ?: throw IOException("Cannot list directory")
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith('.')) continue // hidden files/dirs (.nomedia, .thumbnails…)
                    val mime = c.getString(2)
                    if (mime == Document.MIME_TYPE_DIR) {
                        if (visited.add(id)) pending.add(id to name)
                    } else {
                        files += ScannedFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                            name = name,
                            size = if (c.isNull(3)) 0L else c.getLong(3),
                            lastModified = if (c.isNull(4)) 0L else c.getLong(4),
                            parentUri = dirUri,
                            parentName = dirName,
                            isAtRoot = dirId == rootId,
                        )
                    }
                }
            }
        }
        return files
    }

    private companion object {
        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
