package com.untangle.feature.todo.domain.repository

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import kotlinx.coroutines.flow.Flow

/**
 * Feature-scoped repository abstraction for the "할 일"(홈) slice (TEA-295). Declared in
 * `domain/repository/` so use cases depend only on this interface; the local-only implementation
 * ([com.untangle.feature.todo.data.repository.TodoRepositoryImpl]) lives in `data/repository/`
 * and is bound via `@Binds`. That implementation is **thin** (#108): it just maps each raw
 * `TaskDao` stream through the `data/mapper/` ACL — the sectioning/join into a home snapshot moved
 * up to [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]. It still owns the
 * write-side concerns the #95 contract makes the feature responsible for: Entity↔domain mapping,
 * UUID id generation, the pinned UTC ISO-8601-ms timestamp stamping and soft delete. presentation/
 * domain only ever see pure [Todo]/[Subtask] domain values, never `TaskEntity`. [Importance]/
 * [TaskStatus] are the shared core:common types (#110).
 *
 * Todo is **offline-only**: Room is the single source of truth and there is no server sync. Reads
 * are reactive [Flow] (Room re-emits on every write); writes are `suspend`. Stays `internal` —
 * the vertical slice never exposes its data layer.
 */
internal interface TodoRepository {

    /**
     * Active top-level tasks (parents only), already ordered importance high→low (DAO `CASE`).
     * Each [Todo] carries `subtasks = emptyList()` — the children are joined on in
     * [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]. Re-emits on any write.
     */
    fun observeActiveTasks(): Flow<List<Todo>>

    /** Completed top-level tasks (the "완료" section), parents only, `subtasks = emptyList()`. */
    fun observeDoneTasks(): Flow<List<Todo>>

    /**
     * Every subtask row (`parent_id IS NOT NULL`) across all parents, each carrying its
     * [Subtask.parentId] so the use case can `groupBy` and attach children to their parent.
     */
    fun observeSubtasks(): Flow<List<Subtask>>

    /**
     * Observe the 보관함 page: archived (status = 'archived') top-level tasks in sibling run order
     * (#99). A lean list — the 보관함 cards render title-only (restore on tap), so no subtask join
     * is needed here (each [Todo] carries `subtasks = emptyList()`). Re-emits when a task is
     * archived / restored.
     */
    fun observeArchived(): Flow<List<Todo>>

    /**
     * Manually add a todo (§2 — AI-free, no network, zero latency). Always inserted as
     * [TaskStatus.ACTIVE] with a **fixed [Importance.LOW]** — there is no importance parameter since
     * #138: 우선순위 UI가 은퇴해 사용자가 지정할 경로가 자체가 없다(컬럼은 모바일 공동 스키마라
     * 유지되며, AI/서버가 넣는 값과 구분된다).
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
        estimatedMinutes: Int?,
        parentId: String? = null,
        memo: String? = null,
    ): String

    /**
     * Partially edit the user-editable detail fields (edit sheet, §4-B follow-up): title / memo /
     * estimatedMinutes only (**importance dropped in #138** — the sheet has no priority control, so
     * the stored value must survive an edit). Lifecycle `status`, `importance`, the non-destructive
     * AI `sourceExcerpt` and `parentId` are preserved — this is deliberately NOT an upsert
     * (whole-row replace would clobber fields the domain model doesn't carry). Being a user
     * content edit, it stamps both `edited_at` (the AI "locked" marker) and `updated_at` (#95).
     */
    suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?)

    /**
     * 하위작업 인라인 제목 편집 (#138) — an even narrower partial update than [updateDetails]:
     * **title only**, preserving memo / importance / estimatedMinutes / status. Like any user
     * content edit it stamps both `edited_at` and `updated_at` (#95). Blank titles are filtered
     * upstream (presentation), so the seam itself just writes what it is given.
     */
    suspend fun updateTitle(id: String, title: String)

    /** Move a single todo to a new lifecycle [status] (check-toggle / archive / restore). */
    suspend fun setStatus(id: String, status: TaskStatus)

    /**
     * Remove a todo — a **soft delete** (#95): the implementation stamps `deleted_at` and every
     * read query filters the row out; the row itself is kept (hard DELETE is forbidden by the
     * mobile contract).
     */
    suspend fun delete(id: String)
}
