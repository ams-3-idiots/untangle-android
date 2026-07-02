package com.untangle.feature.todo.di

import com.untangle.feature.todo.data.remote.TodoSyncService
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
 * owns only the transport elements (#25). Hilt `@Module`s live in `di/`, not `data/`
 * (contract §4).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object TodoNetworkModule {

    @Provides
    @Singleton
    fun providesTodoSyncService(retrofit: Retrofit): TodoSyncService =
        retrofit.create(TodoSyncService::class.java)
}
