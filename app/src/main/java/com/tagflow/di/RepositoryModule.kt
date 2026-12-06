package com.tagflow.di

import com.tagflow.core.permissions.MediaStoreWritePermission
import com.tagflow.core.permissions.WritePermissionPolicy
import com.tagflow.data.preferences.DataStoreSettingsRepository
import com.tagflow.data.repository.LibraryRepositoryImpl
import com.tagflow.data.repository.LyricsRepositoryImpl
import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.data.tags.JaudiotaggerAudioTagEngine
import com.tagflow.domain.audio.AudioTagEngine
import com.tagflow.domain.repository.LibraryRepository
import com.tagflow.domain.repository.LyricsRepository
import com.tagflow.domain.repository.SettingsRepository
import com.tagflow.domain.repository.TagEditorRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    abstract fun bindLibraryRepository(implementation: LibraryRepositoryImpl): LibraryRepository

    @Binds
    abstract fun bindLyricsRepository(implementation: LyricsRepositoryImpl): LyricsRepository

    @Binds
    abstract fun bindSettingsRepository(
        implementation: DataStoreSettingsRepository
    ): SettingsRepository

    @Binds
    abstract fun bindAudioTagEngine(implementation: JaudiotaggerAudioTagEngine): AudioTagEngine

    @Binds
    abstract fun bindTagEditorRepository(
        implementation: TagEditorRepositoryImpl
    ): TagEditorRepository

    @Binds
    abstract fun bindWritePermissionPolicy(
        implementation: MediaStoreWritePermission
    ): WritePermissionPolicy
}
