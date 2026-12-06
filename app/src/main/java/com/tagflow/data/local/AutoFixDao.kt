package com.tagflow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AutoFixDao {

    @Query("SELECT * FROM autofix_items ORDER BY createdAt ASC")
    suspend fun getAll(): List<AutoFixItemEntity>

    @Query("SELECT * FROM autofix_items WHERE mediaStoreId = :id")
    suspend fun getById(id: Long): AutoFixItemEntity?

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
