package com.tagflow.domain.model

data class AudioTechnicalInfo(
    val format: AudioFormat,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val channels: Int?,
    val durationMs: Long,
    val sizeBytes: Long,
    val codec: String?
)
