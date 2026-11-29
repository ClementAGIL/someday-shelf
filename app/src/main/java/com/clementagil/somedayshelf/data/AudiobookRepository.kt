package com.clementagil.somedayshelf.data

import com.clementagil.somedayshelf.core.database.dao.AudiobookDao
import com.clementagil.somedayshelf.core.database.entity.AudiobookEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookProgressEntity
import com.clementagil.somedayshelf.core.database.entity.AudiobookTrackEntity
import com.clementagil.somedayshelf.core.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the player needs: audiobook, tracks and per-book playback state. */
@Singleton
class AudiobookRepository @Inject constructor(
    private val dao: AudiobookDao,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    fun observe(id: Long): Flow<AudiobookEntity?> = dao.observeById(id)

    suspend fun get(id: Long): AudiobookEntity? = withContext(io) { dao.getById(id) }

    suspend fun tracks(id: Long): List<AudiobookTrackEntity> = withContext(io) { dao.getTracks(id) }

    suspend fun progress(id: Long): AudiobookProgressEntity? = withContext(io) { dao.getProgress(id) }

    suspend fun mostRecentProgress(): AudiobookProgressEntity? = withContext(io) { dao.getMostRecentProgress() }

    suspend fun saveProgress(id: Long, trackIndex: Int, positionMs: Long, speed: Float) = withContext(io) {
        dao.upsertProgress(
            AudiobookProgressEntity(
                audiobookId = id,
                currentTrackIndex = trackIndex.coerceAtLeast(0),
                positionMs = positionMs.coerceAtLeast(0),
                playbackSpeed = speed,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun finishIfReading(id: Long) = withContext(io) { dao.finishIfReading(id, System.currentTimeMillis()) }

    suspend fun markPlayed(id: Long) = withContext(io) { dao.markPlayed(id, System.currentTimeMillis()) }
}
