package com.untangle.feature.todo.di

import com.untangle.feature.todo.data.OfflineFirstTodoRepository
import com.untangle.feature.todo.domain.TodoRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the todo feature's [TodoRepository] (domain) to its offline-first implementation
 * (data). Feature Hilt `@Module`s live in the `di/` package — not scattered in `data/`.
 *
 * `internal` + `@InstallIn(SingletonComponent)`: the binding is available app-wide for
 * constructor injection into this slice's use cases, but the types stay inside the feature
 * (vertical slice). `TodoDao` itself is provided by core:database's own module.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoDataModule {

    @Binds
    abstract fun bindTodoRepository(impl: OfflineFirstTodoRepository): TodoRepository
}
