package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.model.Todo
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository abstraction for the Today (오늘) slice. Declared in
 * `domain/repository/` so use cases depend only on this interface; the offline-first
 * implementation ([com.untangle.feature.todo.data.repository.OfflineFirstTodoRepository]) lives
 * in `data/repository/` and is bound via `@Binds`. That implementation composes the local
 * datasource (core:database `TodoDao` = offline-first SSOT) and the remote datasource
 * (`data/remote/`), performing the Entity<->domain ACL mapping entirely inside `data/repository/` —
 * presentation/domain only ever see pure [Todo] domain values, never `TodoEntity`.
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

    /**
     * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
     *
     * Remote → Room sync: fetches todos from the server (mock fixture in debug) and merges
     * them into the local SSOT. Returns `null` on success and a [SyncError] otherwise —
     * errors travel **as values**, never as transport exceptions (those are translated once,
     * inside the data implementation). Screen data is unaffected either way: the observed
     * Flow re-emits after the Room commit (offline-first).
     */
    suspend fun refreshTodos(): SyncError?
}
