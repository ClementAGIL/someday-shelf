package com.clementagil.somedayshelf.library.metadata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.clementagil.somedayshelf.core.model.BookFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.util.Error
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import java.io.IOException
import javax.inject.Inject
import timber.log.Timber

data class BookMetadata(
    val title: String? = null,
    val author: String? = null,
    val subjects: List<String> = emptyList(),
    val totalPages: Int? = null,
    /** Caller owns the bitmap and must recycle it (CoverStore.save does). */
    val cover: Bitmap? = null,
)

/** Extracts title/author/subjects/page count/cover. Every failure degrades to "no metadata". */
class BookMetadataExtractor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val assetRetriever: AssetRetriever,
    private val publicationOpener: PublicationOpener,
) {
    suspend fun extract(uri: Uri, format: BookFormat): BookMetadata = when (format) {
        BookFormat.EPUB, BookFormat.CBZ -> extractWithReadium(uri, isComic = format == BookFormat.CBZ)
        BookFormat.PDF -> extractPdf(uri)
        BookFormat.TXT -> BookMetadata()
    }

    private suspend fun extractWithReadium(uri: Uri, isComic: Boolean): BookMetadata {
        val url = uri.toAbsoluteUrl() ?: return BookMetadata()
        val asset = assetRetriever.retrieve(url).getOrElse {
            Timber.w("Cannot retrieve asset: %s", it.describe())
            return BookMetadata()
        }
        val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrElse {
            Timber.w("Cannot open publication: %s", it.describe())
            asset.close()
            return BookMetadata()
        }
        return try {
            val metadata = publication.metadata
            BookMetadata(
                // CBZ titles are usually synthesised from the archive name; keep the file name instead.
                title = metadata.title?.trim()?.takeIf { it.isNotEmpty() && !isComic },
                author = metadata.authors.mapNotNull { it.name.trim().takeIf(String::isNotEmpty) }
                    .takeIf { it.isNotEmpty() }?.joinToString(", "),
                subjects = metadata.subjects.mapNotNull { it.name.trim().takeIf(String::isNotEmpty) }.distinct(),
                totalPages = if (isComic) publication.readingOrder.size else metadata.numberOfPages,
                cover = publication.cover(),
            )
        } finally {
            publication.close()
        }
    }

    private fun extractPdf(uri: Uri): BookMetadata = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val cover = if (renderer.pageCount > 0) {
                    renderer.openPage(0).use { page ->
                        val width = PDF_COVER_WIDTH
                        val height = (width.toFloat() * page.height / page.width).toInt().coerceIn(1, width * 3)
                        createBitmap(width, height).also {
                            it.eraseColor(Color.WHITE) // PDF pages are transparent by default
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                } else {
                    null
                }
                BookMetadata(totalPages = renderer.pageCount, cover = cover)
            }
        } ?: BookMetadata()
    } catch (e: IOException) {
        Timber.w(e, "Unreadable PDF")
        BookMetadata()
    } catch (e: SecurityException) {
        // Password-protected PDFs are rejected by PdfRenderer.
        Timber.w(e, "Protected PDF")
        BookMetadata()
    }

    /** Readium errors wrap their causes; the root cause is what explains a failure. */
    private fun Error.describe(): String =
        generateSequence<Error>(this) { it.cause }.joinToString(" <- ") { it.message }

    private companion object {
        const val PDF_COVER_WIDTH = 480
    }
}
