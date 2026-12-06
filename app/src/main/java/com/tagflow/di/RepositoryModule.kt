package com.tagflow.di

import com.tagflow.data.repository.TagEditorRepositoryImpl
import com.tagflow.domain.repository.TagEditorRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindTagEditorRepository(impl: TagEditorRepositoryImpl): TagEditorRepository
}
