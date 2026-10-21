package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.repository.ChatRepositoryImpl
import com.untangle.feature.chat.data.repository.ReportRepositoryImpl
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ChatRepositoryModule {

    @Binds
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository

}
