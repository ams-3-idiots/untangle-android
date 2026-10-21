package com.untangle.feature.notice.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.feature.notice.data.local.NoticeStorageCleaner
import com.untangle.feature.notice.data.repository.NoticeRepositoryImpl
import com.untangle.feature.notice.domain.repository.NoticeRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NoticeRepositoryModule {

    @Binds
    abstract fun bindNoticeRepository(impl: NoticeRepositoryImpl): NoticeRepository

    @Binds
    @IntoSet
    abstract fun bindNoticeStorageCleaner(impl: NoticeStorageCleaner): CacheCleaner
}
