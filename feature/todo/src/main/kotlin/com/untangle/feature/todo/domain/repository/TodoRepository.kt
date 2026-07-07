package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.TodoHome
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository abstraction for the "할 일"(홈) slice (TEA-295). Declared in
 * `domain/repository/` so use cases depend only on this interface; the offline-first
 * implementation ([com.untangle.feature.todo.data.repository.OfflineFirstTodoRepository]) lives
 * in `data/repository/` and is bound via `@Binds`. That implementation composes the local
 * datasource (core:database `TodoDao` = offline-first SSOT) and the remote datasource
 * (`data/remote/`), performing the Entity↔domain ACL mapping entirely inside `data/repository/` —
 * presentation/domain only ever see pure [TodoHome]/[com.untangle.feature.todo.domain.model.Todo]
 * domain values, never `TodoEntity`.
 *
 * Reads are reactive [Flow] (Room re-emits on every write); writes are `suspend`.
 * Stays `internal` — the vertical slice never exposes its data layer.
 */
internal interface TodoRepository {

    /**
     * Observe the whole home screen: active (importance high→low) + done + archived sections,
     * with each parent's subtask progress + first active subtask joined in. Re-emits on any
     * write to the underlying table.
     */
    fun observeHome(): Flow<TodoHome>

    /**
     * Manually add a todo (§2 — AI-free, no network, zero latency). Always inserted as
     * [TaskStatus.ACTIVE]; [importance] defaults to [Importance.MEDIUM] at the use-case layer.
     * Pass a non-null [parentId] to insert a **subtask** of that parent (edit sheet's
     * [+ 하위 작업 추가], §4-B follow-up) — top-level todos leave it `null`.
     *
     * Returns the new row id (Room `@Upsert` rowid) so the add sheet's [⋯] handoff can jump
     * straight to the edit sheet for the just-inserted todo (§4-C ③). Subtask inserts ignore it.
     */
    suspend fun add(title: String, importance: Importance, estimatedMinutes: Int?, parentId: Long? = null): Long

    /**
     * Partially edit the user-editable detail fields (edit sheet, §4-B follow-up): title / memo /
     * importance / estimatedMinutes only. Lifecycle `status`, the non-destructive AI `raw` and
     * `parentId` are preserved — this is deliberately NOT an upsert (whole-row replace would
     * clobber fields the domain model doesn't carry).
     */
    suspend fun updateDetails(id: Long, title: String, memo: String?, importance: Importance, estimatedMinutes: Int?)

    /** Move a single todo to a new lifecycle [status] (check-toggle / archive / restore). */
    suspend fun setStatus(id: Long, status: TaskStatus)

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
