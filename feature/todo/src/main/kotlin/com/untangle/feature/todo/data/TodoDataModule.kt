package com.untangle.feature.todo.data

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the todo feature's [TodoRepository] to its offline-first implementation.
 *
 * `internal` + `@InstallIn(SingletonComponent)`: the binding is available app-wide for
 * constructor injection into this slice's use cases, but the type stays inside the
 * feature (vertical slice). `TodoDao` itself is provided by core:database's own module.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoDataModule {

    @Binds
    abstract fun bindTodoRepository(impl: OfflineFirstTodoRepository): TodoRepository
}
