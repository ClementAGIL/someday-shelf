package com.clementagil.somedayshelf.reader.paged

import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.database.entity.BookEntity
import com.clementagil.somedayshelf.core.di.ApplicationScope
import com.clementagil.somedayshelf.core.di.IoDispatcher
import com.clementagil.somedayshelf.data.ReadingProgressRepository
import com.clementagil.somedayshelf.data.SettingsRepository
import com.clementagil.somedayshelf.sessions.ReadingSessionTrackerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import timber.log.Timber
import javax.inject.Inject

/** CBZ comics: Readium parses the archive, pages are rendered by the shared paged reader. */
@HiltViewModel
class ComicReaderViewModel @Inject constructor(
    savedState: SavedStateHandle,
    progressRepository: ReadingProgressRepository,
    settingsRepository: SettingsRepository,
    sessionTrackerFactory: ReadingSessionTrackerFactory,
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @ApplicationScope appScope: CoroutineScope,
) : PagedReaderViewModel(savedState, progressRepository, settingsRepository, sessionTrackerFactory, appScope) {

    override suspend fun openSource(book: BookEntity): PageSource {
        val url = book.fileUri.toUri().toAbsoluteUrl() ?: throw PageSourceException(R.string.reader_error_open)
        val asset = assetRetriever.retrieve(url).getOrElse {
            Timber.w("Comic retrieve failed: %s", it.message)
            throw PageSourceException(R.string.reader_error_open)
        }
        val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrElse {
            Timber.w("Comic open failed: %s", it.message)
            asset.close()
            throw PageSourceException(R.string.reader_error_open)
        }
        return ComicPageSource(publication, io.limitedParallelism(1))
    }
}
