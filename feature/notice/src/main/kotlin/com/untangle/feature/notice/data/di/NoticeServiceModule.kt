package com.untangle.feature.notice.data.di

import com.untangle.feature.notice.data.remote.service.NoticeService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object NoticeServiceModule {

    @Provides
    @Singleton
    fun providesNoticeService(retrofit: Retrofit): NoticeService =
        retrofit.create(NoticeService::class.java)
}
