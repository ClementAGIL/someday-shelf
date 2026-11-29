package com.clementagil.somedayshelf.library.metadata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores downscaled cover thumbnails in `filesDir/covers`. File names carry a timestamp so a re-extracted
 * cover gets a new path and image caches keyed by path never show a stale picture.
 */
@Singleton
class CoverStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dir = File(context.filesDir, "covers")

    /** Saves [bitmap] (recycled afterwards) and returns the absolute path, or null on failure. */
    fun save(prefix: String, bitmap: Bitmap): String? {
        if (!dir.exists() && !dir.mkdirs()) return null
        val scaled = downscale(bitmap)
        val target = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
        val tmp = File(dir, "${target.name}.tmp")
        return try {
            tmp.outputStream().use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) throw IOException("compress failed")
            }
            if (!tmp.renameTo(target)) throw IOException("rename failed")
            target.absolutePath
        } catch (_: IOException) {
            tmp.delete()
            null
        } finally {
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
    }

    /** Decodes encoded image bytes (embedded audio art, folder.jpg) with subsampling, then saves them. */
    fun save(prefix: String, encoded: ByteArray): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= MAX_HEIGHT && bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return save(prefix, bitmap)
    }

    /** Deletes covers that are no longer referenced; only files inside the covers directory are touched. */
    fun delete(paths: Collection<String?>) {
        val root = dir.canonicalFile
        paths.filterNotNull().map(::File).forEach { file ->
            if (file.canonicalFile.parentFile == root) file.delete()
        }
    }

    private fun downscale(bitmap: Bitmap): Bitmap {
        val ratio = minOf(MAX_WIDTH.toFloat() / bitmap.width, MAX_HEIGHT.toFloat() / bitmap.height)
        if (ratio >= 1f) return bitmap
        return bitmap.scale((bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1))
    }

    private companion object {
        const val MAX_WIDTH = 480
        const val MAX_HEIGHT = 720
        const val JPEG_QUALITY = 85
    }
}
