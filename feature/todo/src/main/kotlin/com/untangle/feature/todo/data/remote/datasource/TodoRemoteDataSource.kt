package com.untangle.feature.todo.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.todo.data.remote.dto.TodoDto
import com.untangle.feature.todo.data.remote.service.TodoSyncService
import javax.inject.Inject

/**
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
 *
 * Thin remote datasource for the todo slice: it owns the network call + the `checkResponse`
 * unwrap and hands the repository a plain `List<TodoDto>` (api-dto-code-gen §4). This keeps
 * `OfflineFirstTodoRepository` focused on *orchestration* — local + remote composition and
 * DTO→Entity merge — while the transport concern (unwrap 2xx body / throw on non-2xx) lives
 * here. It does **not** translate exceptions: `HttpResponseException` (non-2xx) and
 * `IOException` (offline/transport) propagate up so the repository's single `runCatching`
 * fold stays the one and only error-translation point.
 *
 * Constructor-injected (no Hilt module needed); the [TodoSyncService] it depends on is
 * `@Provides`d by `TodoServiceModule` (`data/di/`) from core:network's shared Retrofit.
 */
internal class TodoRemoteDataSource @Inject constructor(
    private val service: TodoSyncService,
) {

    /** Fetch + unwrap. Throws `HttpResponseException` on non-2xx; `IOException` propagates on transport failure. */
    suspend fun fetchTodos(): List<TodoDto> =
        checkResponse(service.getTodos()) { body -> body.todos.orEmpty() }
}
