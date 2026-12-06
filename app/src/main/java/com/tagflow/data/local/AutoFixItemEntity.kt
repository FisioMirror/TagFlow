package com.tagflow.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "autofix_items")
data class AutoFixItemEntity(
    @PrimaryKey val mediaStoreId: Long,
    val trackUri: String,
    val snapshotTitle: String?,
    val snapshotArtist: String?,
    val snapshotAlbum: String?,
    val status: String = "PENDING",
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val appliedFields: String? = null,
    val source: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
