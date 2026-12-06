package com.tagflow.di

import android.content.Context
import androidx.room.Room
import com.tagflow.data.history.HistoryArtifactStore
import com.tagflow.data.local.CachedTrackDao
import com.tagflow.data.local.ChangeHistoryDao
import com.tagflow.data.local.LyricsCacheDao
import com.tagflow.data.local.TagFlowDatabase
import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.domain.repository.TagEditorRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TagFlowDatabase =
        Room.databaseBuilder(context, TagFlowDatabase::class.java, "tagflow.db")
            .addMigrations(TagFlowDatabase.MIGRATION_1_2, TagFlowDatabase.MIGRATION_2_3)
            .build()

    @Provides
    @Singleton
    fun provideHistoryArtifactStore(@ApplicationContext context: Context): HistoryArtifactStore =
        HistoryArtifactStore(context)

    @Provides
    fun provideChangeHistoryDao(database: TagFlowDatabase): ChangeHistoryDao =
        database.changeHistoryDao()

    @Provides
    fun provideLyricsCacheDao(database: TagFlowDatabase): LyricsCacheDao =
        database.lyricsCacheDao()

    @Provides
    fun provideCachedTrackDao(database: TagFlowDatabase): CachedTrackDao =
        database.cachedTrackDao()

    @Binds
    @Singleton
    fun bindTagEditorRepository(impl: TagEditorRepositoryImpl): TagEditorRepository
}