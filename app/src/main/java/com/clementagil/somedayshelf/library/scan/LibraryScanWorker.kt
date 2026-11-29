package com.clementagil.somedayshelf.library.scan

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Runs a full library scan in the background so it survives navigation and process death. */
@HiltWorker
class LibraryScanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanner: LibraryScanner,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        scanner.scanAll()
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "library_scan"
    }
}
