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
    val status: String,
    val appliedFields: String?,
    val source: String?,
    val createdAt: Long,
    val updatedAt: Long
)
