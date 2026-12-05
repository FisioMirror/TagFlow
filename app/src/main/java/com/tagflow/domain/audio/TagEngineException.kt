package com.tagflow.domain.audio

class TagReadException(message: String, cause: Throwable? = null) : Exception(message, cause)

class TagWriteException(message: String, cause: Throwable? = null) : Exception(message, cause)

class SidecarAccessException(message: String, cause: Throwable? = null) : Exception(message, cause)
