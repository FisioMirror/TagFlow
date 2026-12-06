package com.tagflow.domain.model

data class TagHistoryEntry(
    val id: Long,
    val trackUri: String,
    val trackTitle: String,
    val createdAt: Long,
    val appliedFields: List<TagField>,
    val canRevert: Boolean,
    val hasSidecarChange: Boolean = false
)
