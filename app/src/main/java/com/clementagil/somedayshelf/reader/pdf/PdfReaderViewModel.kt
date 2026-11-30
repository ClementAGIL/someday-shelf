package com.clementagil.somedayshelf.reader.pdf

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.di.IoDispatcher
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.reader.paged.PageSource
import com.clementagil.somedayshelf.reader.paged.PageSourceException
import com.clementagil.somedayshelf.reader.paged.PagedReaderViewModel
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    progressRepository: ReadingProgressRepository,
    settingsRepository: SettingsRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope appScope: CoroutineScope,
) : PagedReaderViewModel(savedState, progressRepository, settingsRepository, sessionTrackerFactory, appScope) {

    override suspend fun openSource(book: BookEntity): PageSource = withContext(io) {
        try {
            val descriptor = context.contentResolver.openFileDescriptor(book.fileUri.toUri(), "r")
                ?: throw PageSourceException(R.string.reader_error_open)
            PdfPageRenderer(descriptor, io.limitedParallelism(1))
        } catch (e: IOException) {
            Timber.w(e, "PDF open failed")
            throw PageSourceException(R.string.reader_error_open, e)
        } catch (e: SecurityException) {
            // PdfRenderer rejects password-protected files with a SecurityException.
            Timber.w(e, "PDF is protected or access was revoked")
            throw PageSourceException(R.string.reader_error_protected, e)
        }
    }
}
