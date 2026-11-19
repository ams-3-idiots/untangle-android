package com.untangle.feature.chat.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.feature.chat.data.local.ChatHistoryCleaner
import com.untangle.feature.chat.data.repository.CalendarEventRepositoryImpl
import com.untangle.feature.chat.data.repository.ChatRepositoryImpl
import com.untangle.feature.chat.data.repository.ReportRepositoryImpl
import com.untangle.feature.chat.domain.repository.CalendarEventRepository
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ChatRepositoryModule {

    @Binds
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    abstract fun bindCalendarEventRepository(impl: CalendarEventRepositoryImpl): CalendarEventRepository

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository

    @Binds
    @IntoSet
    abstract fun bindChatHistoryCleaner(impl: ChatHistoryCleaner): CacheCleaner
}
