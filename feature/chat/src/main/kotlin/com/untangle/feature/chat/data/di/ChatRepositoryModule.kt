package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.repository.ChatRepositoryImpl
import com.untangle.feature.chat.data.repository.ReportRepositoryImpl
import com.untangle.feature.chat.domain.repository.ChatRepository
import com.untangle.feature.chat.domain.repository.ReportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the chat feature's repository interfaces (`domain/repository/`) to their implementations
 * (`data/repository/`): [ChatRepository]→[ChatRepositoryImpl] (offline-first 담기 over Room,
 * mirroring feature:todo's `TodoRepositoryModule` [#84]) and [ReportRepository]→[ReportRepositoryImpl]
 * (remote-only AI-response reporting [#91]). Feature Hilt `@Module`s live in the `data/di/` package.
 *
 * `internal` + `@InstallIn(SingletonComponent)`: the bindings are available app-wide for constructor
 * injection into `ChatViewModel`, but the types stay inside the feature (vertical slice). `TaskDao`
 * (core:database) and the shared `Retrofit` (core:network, via `ChatServiceModule`) are provided by
 * their own modules.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ChatRepositoryModule {

    @Binds
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository
}
