package com.untangle.feature.todo.data.di

import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.data.repository.OfflineFirstTodoRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the todo feature's [TodoRepository] (`domain/repository/`) to its offline-first
 * implementation (`data/repository/`). Feature Hilt `@Module`s live in the `data/di/` package.
 *
 * `internal` + `@InstallIn(SingletonComponent)`: the binding is available app-wide for
 * constructor injection into this slice's use cases, but the types stay inside the feature
 * (vertical slice). `TodoDao` itself is provided by core:database's own module.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoRepositoryModule {

    @Binds
    abstract fun bindTodoRepository(impl: OfflineFirstTodoRepository): TodoRepository
}
