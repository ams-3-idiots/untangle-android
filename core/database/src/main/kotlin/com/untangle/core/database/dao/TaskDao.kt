package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local datasource for tasks. Follows the module's offline-first contract:
 *  - reads return reactive [Flow] (Room is the single source of truth),
 *  - writes are `suspend`.
 *
 * Contract invariants (issue #95 — see [TaskEntity] for the column contract):
 *  - **Soft delete**: every read query guards with `deleted_at IS NULL`; per-row deletion
 *    is [softDelete], which stamps `deleted_at` instead of issuing a DELETE. The single
 *    documented exception is [deleteAll] (account deletion, #150).
 *  - **Sort axis = `sort_order`**: ids are UUIDs, so `ORDER BY id` is meaningless.
 *    Insertion order is carried by gap-allocated `sort_order` (1024 apart per sibling
 *    group — [nextSortOrder] hands out the next slot).
 *  - **Lowercase status**: filters use the canonical `'active'|'done'|'archived'`.
 *  - **Integer importance**: `1(높음) < 2(중간) < 3(낮음)` sorts naturally ASC; `NULL`
 *    (미지정) is pushed last via a NULL-check CASE (the old name-based CASE is retired).
 *  - **Timestamp discipline**: every write refreshes `updated_at`; `edited_at` is set
 *    only by user content edits ([updateDetails]·[updateTitle]) — the AI "locked" marker.
 *    Values are caller-supplied UTC ISO-8601 ms strings (never computed here).
 *
 * The home screen is fed by three top-level section streams ([observeActive]/
 * [observeDone]/[observeArchived], each **parents only**, i.e. `parent_id IS NULL`).
 * Child **rows** (inline expand, edit sheet) come from [observeSubtasks]; the feature
 * joins them to each parent by `parentId` and derives progress in presentation.
 * Splitting into separate Flows (rather than one @Relation graph) keeps each query
 * trivial to `combine` in the feature layer.
 *
 * Public so it can be provided by Hilt and consumed by feature Repositories, which
 * compose this DAO and map Entity↔domain (ACL) in their own `data/` packages.
 */
@Dao
interface TaskDao {

    /**
     * Active top-level tasks: importance 1→2→3 with NULL (미지정) last, then sibling
     * run order (`sort_order`).
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active' AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        """,
    )
    fun observeActive(): Flow<List<TaskEntity>>

    /** Completed top-level tasks (the "완료" section), by sibling run order. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'done' AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeDone(): Flow<List<TaskEntity>>

    /** Archived top-level tasks (the "보관함" section), by sibling run order. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'archived' AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeArchived(): Flow<List<TaskEntity>>

    /**
     * Every non-deleted subtask **row** (`parent_id IS NOT NULL`) across all parents,
     * ordered by `(parent_id, sort_order)` so the feature can `groupBy { it.parentId }`
     * into run-ordered lists and attach them to each parent's home item (the card's
     * inline expand). No status filter — done children render struck-through, they are
     * not dropped, so the expanded list and the derived "n/m" progress stay consistent.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NOT NULL AND deleted_at IS NULL
        ORDER BY parent_id, sort_order
        """,
    )
    fun observeSubtasks(): Flow<List<TaskEntity>>

    /**
     * The non-deleted subtask rows of a single [parentId], in sibling run order
     * (`sort_order`). The edit sheet's focused, decoupled stream so add-subtask /
     * check toggles reflect responsively without depending on the whole-app home
     * re-emission. Overload of [observeSubtasks]; Room dispatches on signature.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id = :parentId AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeSubtasks(parentId: String): Flow<List<TaskEntity>>

    /**
     * A single live (non-deleted) row by [id], or null. Suspend one-shot read (not a
     * Flow): consumed by feature:chat's Split-with-context path to resolve the target
     * task's title for the context card. Reads that need reactivity return Flow.
     */
    @Query("SELECT * FROM tasks WHERE id = :id AND deleted_at IS NULL")
    suspend fun getTask(id: String): TaskEntity?

    /**
     * Insert-or-replace by the UUID PK. Returns [Unit] — with a String PK there is no
     * meaningful rowid to hand back; the caller already knows the id it generated.
     */
    @Upsert
    suspend fun upsert(task: TaskEntity)

    /**
     * Next gap-ordered `sort_order` slot among the siblings of [parentId]
     * (`MAX + 1024`, starting at 1024 for the first sibling; pass null for top-level
     * tasks — `IS :parentId` NULL-matches). The MAX deliberately includes soft-deleted
     * rows so a freed slot is never reissued. Gap-exhaustion renumbering is out of
     * scope (follow-up).
     */
    @Query(
        """
        SELECT COALESCE(MAX(sort_order), 0) + 1024 FROM tasks
        WHERE parent_id IS :parentId
        """,
    )
    suspend fun nextSortOrder(parentId: String?): Long

    /**
     * Partial update of the user-editable detail fields for the detail sheet
     * (title / memo / estimatedMinutes). Deliberately does NOT touch
     * [TaskEntity.status], [TaskEntity.sourceExcerpt], [TaskEntity.parentId] or
     * [TaskEntity.sortOrder], so lifecycle state and the non-destructive AI original
     * survive an edit — avoiding the whole-row-replace footgun of [upsert] fed by a
     * lossy domain→Entity mapping. This is a **user content edit**, so it stamps both
     * [editedAt] (the "locked" marker) and [updatedAt].
     *
     * **`importance` is not written (#138):** the detail sheet no longer edits 우선순위
     * (UI 은퇴 — 컬럼·서버 계약은 그대로 유지), so this partial update leaves the column
     * alone entirely rather than overwriting whatever the AI/server put there with a
     * client-side default.
     */
    @Query(
        """
        UPDATE tasks
        SET title = :title, memo = :memo,
            estimated_minutes = :estimatedMinutes,
            edited_at = :editedAt, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
        editedAt: String,
        updatedAt: String,
    )

    /**
     * Narrow partial update for inline title editing (하위작업 행 인라인 편집, #138):
     * writes the title only. `memo` / `importance` / `estimated_minutes` / `status` /
     * `parent_id` / `sort_order` are untouched — this is deliberately narrower than
     * [updateDetails] so a row whose other fields the caller doesn't have in hand can
     * still be renamed safely. It is a **user content edit**, so it stamps both
     * `edited_at` and `updated_at` (#95 규율).
     */
    @Query("UPDATE tasks SET title = :title, edited_at = :editedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, editedAt: String, updatedAt: String)

    /**
     * Change a single row's lifecycle status (lowercase 'active'|'done'|'archived').
     * Refreshes [updatedAt] only — a status flip is not a content edit, so
     * `edited_at` is untouched.
     */
    @Query("UPDATE tasks SET status = :status, updated_at = :updatedAt WHERE id = :id")
    suspend fun setStatus(id: String, status: String, updatedAt: String)

    /**
     * Soft delete: stamps [deletedAt] (and [updatedAt]) — the row stays in the table
     * and every read query filters it out. Hard DELETE is forbidden by the mobile
     * contract; there is intentionally no `DELETE`-statement method on this DAO.
     */
    @Query("UPDATE tasks SET deleted_at = :deletedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String, updatedAt: String)

    /**
     * Hard-deletes **every** row — the on-device wipe that follows a successful account
     * deletion (`DELETE me`, #150). This is the **one documented exception** to the
     * soft-delete rule (#95), and it exists only for that caller.
     *
     * The rule exists so a deleted row can still be reconciled with the server (tombstone
     * semantics: the sync layer needs to know *that* something was deleted). Once the
     * server-side account is gone there is nothing left to reconcile with, and keeping
     * tombstones would mean the user's task titles survive on the device after they asked
     * for the account to be erased — the opposite of what the action promises. So the
     * account-deletion path drops the rows physically instead of stamping `deleted_at`.
     *
     * Not for per-row deletion (use [softDelete]) and not for "clear the list" UX.
     */
    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
