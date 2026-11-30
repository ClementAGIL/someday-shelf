package com.clementagil.somedayshelf.player

/**
 * How far back to go when playback resumes after a pause: the longer the break, the more context is
 * replayed. Short pauses (under a minute) resume exactly where they stopped.
 */
object SmartRewind {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS

    fun rewindMs(pausedForMs: Long): Long = when {
        pausedForMs < MINUTE_MS -> 0L
        pausedForMs < HOUR_MS -> 10_000L
        pausedForMs < DAY_MS -> 20_000L
        else -> 30_000L
    }
}
