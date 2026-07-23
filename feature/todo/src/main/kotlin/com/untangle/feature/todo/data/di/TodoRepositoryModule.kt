package com.untangle.feature.todo.data.di

import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.data.repository.TodoRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** [TodoRepository] → 구현 바인딩. 피처 Hilt `@Module`은 `data/di/` 소재. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoRepositoryModule {

    @Binds
    abstract fun bindTodoRepository(impl: TodoRepositoryImpl): TodoRepository
}
