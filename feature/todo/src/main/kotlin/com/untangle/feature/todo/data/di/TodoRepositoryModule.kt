package com.untangle.feature.todo.data.di

import com.untangle.feature.todo.data.repository.FeedbackRepositoryImpl
import com.untangle.feature.todo.data.repository.NotificationPermissionRepositoryImpl
import com.untangle.feature.todo.data.repository.TodoRepositoryImpl
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.NotificationPermissionRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoRepositoryModule {

    @Binds
    abstract fun bindTodoRepository(impl: TodoRepositoryImpl): TodoRepository

    @Binds
    abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): FeedbackRepository

    @Binds
    abstract fun bindNotificationPermissionRepository(impl: NotificationPermissionRepositoryImpl): NotificationPermissionRepository
}
