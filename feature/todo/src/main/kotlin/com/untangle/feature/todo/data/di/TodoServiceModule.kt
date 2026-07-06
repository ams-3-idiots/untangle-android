package com.untangle.feature.todo.data.di

import com.untangle.feature.todo.data.remote.service.TodoSyncService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Creates this feature's own [TodoSyncService] from the **shared, configured [Retrofit]**
 * that core:network's NetworkModule provides (baseUrl + Header/Auth interceptors +
 * kotlinx converter + debug-only mock seam). The feature owns the service; core:network
 * owns only the transport elements (#25). Hilt `@Module`s live in `data/di/`
 * (contract §4). `TodoRemoteDataSource` is constructor-injected, so it needs no module here.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object TodoServiceModule {

    @Provides
    @Singleton
    fun providesTodoSyncService(retrofit: Retrofit): TodoSyncService =
        retrofit.create(TodoSyncService::class.java)
}
