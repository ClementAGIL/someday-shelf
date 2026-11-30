package com.clementagil.somedayshelf.reader.paged

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication

/**
 * Comic pages (CBZ) read through Readium's parser, decoded here with subsampling so huge scans never
 * load at full resolution. Readium's own image navigator is not used: its PhotoView pages swallow
 * swipe gestures when hosted in Compose (see CLAUDE.md decision 2).
 */
class ComicPageSource(
    private val publication: Publication,
    private val dispatcher: CoroutineDispatcher,
) : PageSource {
    @Volatile private var closed = false

    override val pageCount: Int = publication.readingOrder.size

    private val cache = object : LruCache<Long, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }

    override suspend fun render(index: Int, widthPx: Int, cached: Boolean): Bitmap? {
        if (index !in 0 until pageCount) return null
        val width = widthPx.coerceIn(1, MAX_WIDTH_PX)
        val key = index.toLong() shl 32 or width.toLong()
        if (cached) cache.get(key)?.let { return it }
        return withContext(dispatcher) {
            if (closed) return@withContext null
            val link = publication.readingOrder[index]
            val resource = publication.get(link) ?: return@withContext null
            val bytes = try {
                resource.read().getOrNull()
            } finally {
                resource.close()
            }
            bytes?.let { decode(it, width) }
        }?.also { if (cached) cache.put(key, it) }
    }

    override suspend fun close() = withContext(dispatcher) {
        if (closed) return@withContext
        closed = true
        cache.evictAll()
        publication.close()
    }

    /** Decodes with the largest power-of-two subsampling that keeps the image at least [targetWidth] wide. */
    private fun decode(bytes: ByteArray, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        // Very tall strips ("webtoons") would still be huge at that width: cap the pixel count too.
        while (bounds.outWidth.toLong() / sample * (bounds.outHeight.toLong() / sample) > MAX_PIXELS) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val MAX_WIDTH_PX = 2048

        /** ~32 MB as ARGB_8888. */
        const val MAX_PIXELS = 8L * 1024 * 1024

        fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
