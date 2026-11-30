package com.clementagil.somedayshelf.reader.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.clementagil.somedayshelf.reader.paged.PageSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Thread-safe facade over [PdfRenderer], which allows a single open page at a time and is not
 * thread-safe: every call is serialised on [dispatcher] (a single-thread view of IO).
 * Rendered pages are kept in a byte-bounded LRU cache.
 *
 * @throws java.io.IOException / SecurityException from the constructor for corrupt or protected files.
 */
class PdfPageRenderer(
    private val descriptor: ParcelFileDescriptor,
    private val dispatcher: CoroutineDispatcher,
) : PageSource {
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private var closed = false

    override val pageCount: Int = renderer.pageCount

    private val cache = object : LruCache<Long, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }

    override suspend fun render(index: Int, widthPx: Int, cached: Boolean): Bitmap? {
        require(index in 0 until pageCount) { "page $index out of range" }
        val width = widthPx.coerceIn(1, MAX_WIDTH_PX)
        val key = index.toLong() shl 32 or width.toLong()
        if (cached) cache.get(key)?.let { return it }
        return withContext(dispatcher) {
            if (closed) return@withContext null
            renderer.openPage(index).use { page ->
                // A corrupt page may report a zero size: render it square rather than divide by zero.
                val height = if (page.width <= 0 || page.height <= 0) {
                    width
                } else {
                    (width.toLong() * page.height / page.width).toInt().coerceIn(1, width * 4)
                }
                createBitmap(width, height).also { bitmap ->
                    bitmap.eraseColor(Color.WHITE) // PDF pages are transparent by default
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }?.also { if (cached) cache.put(key, it) }
    }

    override suspend fun close() = withContext(dispatcher) {
        if (closed) return@withContext
        closed = true
        cache.evictAll()
        renderer.close()
        descriptor.close()
    }

    private companion object {
        // Bounds the uncached 2x "sharp" rendering to ~23 MB on a tall page.
        const val MAX_WIDTH_PX = 2048

        /** An eighth of the heap: a handful of full-width pages on a typical phone. */
        fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
