package com.tagflow.domain.model

enum class CoverSource {
    EMBEDDED,
    LOCAL_FILE,
    ITUNES,
    DEEZER,
    COVER_ART_ARCHIVE,
    AI_ASSISTED
}

class CoverArt(
    val bytes: ByteArray,
    val mimeType: String,
    val source: CoverSource = CoverSource.EMBEDDED
) {
    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is CoverArt &&
                mimeType == other.mimeType &&
                source == other.source &&
                bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()
}
