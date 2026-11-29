package com.clementagil.somedayshelf.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.clementagil.somedayshelf.core.database.entity.ReadingSessionEntity
import com.clementagil.somedayshelf.core.database.entity.UnlockedBadgeEntity
import com.clementagil.somedayshelf.core.database.entity.UserProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingSessionDao {
    @Insert
    suspend fun insert(session: ReadingSessionEntity): Long

    @Update
    suspend fun update(session: ReadingSessionEntity)

    @Query("DELETE FROM reading_session WHERE id = :id")
    suspend fun delete(id: Long)

    /** Sessions whose start lies in [fromMs, toMs). */
    @Query("SELECT * FROM reading_session WHERE startedAt >= :fromMs AND startedAt < :toMs ORDER BY startedAt")
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_session WHERE startedAt >= :fromMs AND startedAt < :toMs ORDER BY startedAt")
    suspend fun getBetween(fromMs: Long, toMs: Long): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_session ORDER BY startedAt")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Query("SELECT MIN(startedAt) FROM reading_session")
    suspend fun firstSessionStart(): Long?

    @Query("SELECT startedAt FROM reading_session")
    suspend fun allStartTimes(): List<Long>

    @Query("SELECT * FROM reading_session ORDER BY startedAt")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Query("UPDATE reading_session SET xpEarned = :xp WHERE id = :id")
    suspend fun setXp(id: Long, xp: Int)
}

@Dao
interface UserProgressDao {
    @Query("SELECT * FROM user_progress WHERE id = ${UserProgressEntity.SINGLETON_ID}")
    fun observe(): Flow<UserProgressEntity?>

    @Query("SELECT * FROM user_progress WHERE id = ${UserProgressEntity.SINGLETON_ID}")
    suspend fun get(): UserProgressEntity?

    @Upsert
    suspend fun upsert(progress: UserProgressEntity)
}

@Dao
interface BadgeDao {
    @Query("SELECT * FROM unlocked_badge")
    fun observeAll(): Flow<List<UnlockedBadgeEntity>>

    @Query("SELECT badgeId FROM unlocked_badge")
    suspend fun getUnlockedIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(badge: UnlockedBadgeEntity): Long
}
