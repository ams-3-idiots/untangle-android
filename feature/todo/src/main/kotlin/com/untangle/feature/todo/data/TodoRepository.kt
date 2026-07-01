package com.untangle.feature.todo.data

import com.untangle.core.model.Todo
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository for the Today (오늘) slice. Composes the local datasource
 * (core:database `TodoDao` = offline-first SSOT) and performs the Entity<->domain ACL
 * mapping entirely inside this `data/` package — presentation/domain only ever see
 * pure [Todo] domain values, never `TodoEntity`.
 *
 * Reads are reactive [Flow] (Room re-emits on every write); writes are `suspend`.
 * Stays `internal` — the vertical slice never exposes its data layer.
 */
internal interface TodoRepository {

    /** Observe all todos as domain values. Re-emits whenever the underlying table changes. */
    fun observeTodos(): Flow<List<Todo>>

    /** Set a todo's done flag (check / uncheck). */
    suspend fun toggleDone(id: Long, done: Boolean)

    /** Permanently remove a todo. */
    suspend fun delete(id: Long)
}
