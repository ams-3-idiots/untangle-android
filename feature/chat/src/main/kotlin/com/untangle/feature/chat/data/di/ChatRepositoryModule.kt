package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.repository.ChatRepositoryImpl
import com.untangle.feature.chat.domain.repository.ChatRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the chat feature's [ChatRepository] (`domain/repository/`) to its offline-first
 * implementation (`data/repository/`), mirroring feature:todo's `TodoRepositoryModule` [#84].
 * Feature Hilt `@Module`s live in the `data/di/` package.
 *
 * `internal` + `@InstallIn(SingletonComponent)`: the binding is available app-wide for constructor
 * injection into `ChatViewModel`, but the types stay inside the feature (vertical slice). `TodoDao`
 * itself is provided by core:database's own module.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ChatRepositoryModule {

    @Binds
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository
}
