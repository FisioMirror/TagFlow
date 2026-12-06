package com.tagflow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChangeHistoryDao {
    @Insert
    suspend fun insert(entry: ChangeHistoryEntity): Long

    @Query("SELECT * FROM change_history ORDER BY created_at DESC")
    fun observeAll(): Flow<List<ChangeHistoryEntity>>

    @Query(
        "SELECT * FROM change_history WHERE track_uri = :trackUri " +
            "ORDER BY created_at DESC"
    )
    fun observeForTrack(trackUri: String): Flow<List<ChangeHistoryEntity>>

    @Query("SELECT * FROM change_history WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): ChangeHistoryEntity?

    @Query("UPDATE change_history SET reverted_at = :revertedAt WHERE id = :id")
    suspend fun markReverted(id: Long, revertedAt: Long)

    @Query("DELETE FROM change_history")
    suspend fun clear()
}

@Dao
interface LyricsCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: CachedLyricsEntity)

    @Query(
        "SELECT * FROM lyrics_cache " +
            "WHERE cache_key = :cacheKey AND expires_at > :now LIMIT 1"
    )
    suspend fun findFresh(cacheKey: String, now: Long): CachedLyricsEntity?

    @Query("DELETE FROM lyrics_cache WHERE expires_at <= :now")
    suspend fun purgeExpired(now: Long)

    @Query("DELETE FROM lyrics_cache")
    suspend fun clear()
}

@Dao
interface CachedTrackDao {
    @Query("SELECT * FROM cached_tracks ORDER BY relative_path, display_name")
    fun observeAll(): Flow<List<CachedTrackEntity>>

    @Query("SELECT * FROM cached_tracks")
    suspend fun getAll(): List<CachedTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<CachedTrackEntity>)

    @Query("DELETE FROM cached_tracks WHERE media_store_id IN (:ids)")
    suspend fun deleteMissing(ids: List<Long>)

    @Query("SELECT * FROM cached_tracks WHERE media_store_id = :mediaStoreId LIMIT 1")
    suspend fun findById(mediaStoreId: Long): CachedTrackEntity?
}
