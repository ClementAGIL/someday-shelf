package com.clementagil.somedayshelf.reader.paged

import android.graphics.Bitmap
import androidx.annotation.StringRes

/** A fixed-layout document rendered page by page as bitmaps (PDF, comics). */
interface PageSource {
    val pageCount: Int

    /**
     * Renders page [index] at about [widthPx] wide (height follows the page ratio). Returns null once
     * closed or when the page cannot be decoded. [cached] = false for transient high-resolution renders.
     */
    suspend fun render(index: Int, widthPx: Int, cached: Boolean = true): Bitmap?

    /** Idempotent. Late [render] calls after closing return null. */
    suspend fun close()
}

/** Opening failed with a user-facing reason. */
class PageSourceException(@param:StringRes val userMessage: Int, cause: Throwable? = null) : Exception(cause)
