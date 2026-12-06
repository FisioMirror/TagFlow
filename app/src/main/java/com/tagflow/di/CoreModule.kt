package com.tagflow.di

import com.tagflow.data.tags.WorkFileConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideWorkFileConfig(): WorkFileConfig = WorkFileConfig()
}
