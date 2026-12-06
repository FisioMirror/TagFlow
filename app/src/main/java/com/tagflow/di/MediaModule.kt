package com.tagflow.di

import com.tagflow.data.media.MediaStoreTrackMetadataProbe
import com.tagflow.data.media.TrackMetadataProbe
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaModule {
    @Binds
    abstract fun bindTrackMetadataProbe(
        implementation: MediaStoreTrackMetadataProbe
    ): TrackMetadataProbe
}
