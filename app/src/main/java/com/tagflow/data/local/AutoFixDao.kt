package com.tagflow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AutoFixDao {

    @Query("SELECT * FROM autofix_items ORDER BY createdAt ASC")
    fun getAll(): Flow<List<AutoFixItemEntity>>

    @Query("SELECT * FROM autofix_items WHERE mediaStoreId = :id")
    fun getById(id: Long): Flow<AutoFixItemEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(item: AutoFixItemEntity)

    @Query(
        """
        UPDATE autofix_items
        SET status = :status, attemptCount = :attempts, lastError = :error,
            appliedFields = :applied, source = :source, updatedAt = :ts
        WHERE mediaStoreId = :id
        """.trimIndent()
    )
    fun updateResult(
        id: Long,
        status: String,
        attempts: Int,
        error: String?,
        applied: String?,
        source: String?,
        ts: Long
    )

    @Query("DELETE FROM autofix_items WHERE status IN ('DONE', 'SKIPPED', 'FAILED')")
    fun clearCompleted()
}
