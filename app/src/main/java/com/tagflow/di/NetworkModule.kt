package com.tagflow.di

import com.tagflow.data.ai.AiMetadataAssistant
import com.tagflow.data.ai.NvidiaAiClient
import com.tagflow.data.online.ItunesOnlineArtworkRepository
import com.tagflow.data.online.LrclibOnlineLyricsRepository
import com.tagflow.data.online.OnlineMetadataRepositoryImpl
import com.tagflow.domain.repository.OnlineArtworkRepository
import com.tagflow.domain.repository.OnlineLyricsRepository
import com.tagflow.domain.repository.OnlineMetadataRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkModule {

    @Binds
    abstract fun bindOnlineLyricsRepository(
        implementation: LrclibOnlineLyricsRepository
    ): OnlineLyricsRepository

    @Binds
    abstract fun bindOnlineArtworkRepository(
        implementation: ItunesOnlineArtworkRepository
    ): OnlineArtworkRepository

    @Binds
    abstract fun bindOnlineMetadataRepository(
        implementation: OnlineMetadataRepositoryImpl
    ): OnlineMetadataRepository

    companion object {
        @Provides
        @Singleton
        fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        @Provides
        @Singleton
        fun provideNvidiaAiClient(client: OkHttpClient): NvidiaAiClient =
            NvidiaAiClient(client)

        @Provides
        @Singleton
        fun provideAiMetadataAssistant(client: NvidiaAiClient): AiMetadataAssistant =
            AiMetadataAssistant(client)
    }
}
