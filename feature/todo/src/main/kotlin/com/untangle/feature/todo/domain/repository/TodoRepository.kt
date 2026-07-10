package com.untangle.feature.todo.domain.repository

import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository abstraction for the "할 일"(홈) slice (TEA-295). Declared in
 * `domain/repository/` so use cases depend only on this interface; the local-only implementation
 * ([com.untangle.feature.todo.data.repository.LocalTodoRepository]) lives in `data/repository/`
 * and is bound via `@Binds`. That implementation wraps the local datasource (core:database
 * `TaskDao` = offline-first SSOT over the mobile-agreed `tasks` schema, #95), performing the
 * Entity↔domain ACL mapping — plus UUID id generation and the pinned UTC ISO-8601-ms timestamp
 * stamping — entirely inside `data/repository/`. presentation/domain only ever see pure
 * [TodoHome]/[com.untangle.feature.todo.domain.model.todo.Todo] domain values, never `TaskEntity`.
 *
 * Todo is **offline-only**: Room is the single source of truth and there is no server sync. Reads
 * are reactive [Flow] (Room re-emits on every write); writes are `suspend`. Stays `internal` —
 * the vertical slice never exposes its data layer.
 */
internal interface TodoRepository {

    /**
     * Observe the home screen: active (importance high→low) + done, with each parent's subtask
     * progress + first active subtask joined in. Re-emits on any write to the underlying table.
     * Archived tasks are excluded — they are served separately by [observeArchived] (#99).
     */
    fun observeHome(): Flow<TodoHome>

    /**
     * Observe the 보관함 page: archived (status = 'archived') top-level tasks in sibling run order
     * (#99). A lean list — the 보관함 cards render title-only (restore on tap), so no
     * subtask-progress join is needed here. Re-emits when a task is archived / restored.
     */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * Manually add a todo (§2 — AI-free, no network, zero latency). Always inserted as
     * [TaskStatus.ACTIVE]; [importance] defaults to [Importance.LOW] at the use-case layer
     * (미지정 기본 Low, #99/#100).
     * An optional [memo] is stored on the new row (normalised at the use-case layer). Pass a
     * non-null [parentId] to insert a **subtask** of that parent (edit sheet's [+ 하위 작업 추가],
     * §4-B follow-up) — top-level todos leave it `null`. The implementation generates the UUID id,
     * stamps `createdAt`/`updatedAt` and claims the next `sort_order` gap slot (#95).
     *
     * Returns the new row's generated UUID id so the add sheet's [⋯] handoff can jump straight to
     * the edit sheet for the just-inserted todo (§4-C ③). Subtask inserts ignore it.
     */
    suspend fun add(
        title: String,
        importance: Importance,
        estimatedMinutes: Int?,
        parentId: String? = null,
        memo: String? = null,
    ): String

    /**
     * Partially edit the user-editable detail fields (edit sheet, §4-B follow-up): title / memo /
     * importance / estimatedMinutes only. Lifecycle `status`, the non-destructive AI
     * `sourceExcerpt` and `parentId` are preserved — this is deliberately NOT an upsert
     * (whole-row replace would clobber fields the domain model doesn't carry). Being a user
     * content edit, it stamps both `edited_at` (the AI "locked" marker) and `updated_at` (#95).
     */
    suspend fun updateDetails(id: String, title: String, memo: String?, importance: Importance, estimatedMinutes: Int?)

    /** Move a single todo to a new lifecycle [status] (check-toggle / archive / restore). */
    suspend fun setStatus(id: String, status: TaskStatus)

    /**
     * Remove a todo — a **soft delete** (#95): the implementation stamps `deleted_at` and every
     * read query filters the row out; the row itself is kept (hard DELETE is forbidden by the
     * mobile contract).
     */
    suspend fun delete(id: String)
}
