package com.untangle.feature.sync.data.di

import com.untangle.feature.sync.data.remote.service.TaskSyncService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object SyncServiceModule {

    @Provides
    @Singleton
    fun providesTaskSyncService(retrofit: Retrofit): TaskSyncService =
        retrofit.create(TaskSyncService::class.java)
}
