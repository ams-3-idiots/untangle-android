package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local datasource for the `tasks` table: reads are reactive [Flow]s (Room = SSOT),
 * writes are `suspend`, every read hides soft-deleted rows, and timestamp/day-key values
 * are caller-supplied — this DAO never asks the clock. Module invariants: 정본
 * `core/database/CLAUDE.md`; behaviour is pinned by `TaskDaoTest`. Section streams are
 * separate Flows (no @Relation graph) so the feature layer can `combine` them trivially.
 */
@Dao
interface TaskDao {

    /**
     * Active top-level tasks planned for [day] (`'YYYY-MM-DD'` logical-day key):
     * importance 1→2→3 with NULL (미지정) last, then sibling run order (`sort_order`).
     * The day filter is exact-match — unassigned rows never surface here.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active' AND planned_for = :day
          AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        """,
    )
    fun observeActive(day: String): Flow<List<TaskEntity>>

    /** Completed top-level tasks planned for [day], in sibling run order. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'done' AND planned_for = :day
          AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeDone(day: String): Flow<List<TaskEntity>>

    /** Archived top-level tasks. Deliberately not day-scoped — the archive spans all time. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'archived' AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeArchived(): Flow<List<TaskEntity>>

    /**
     * Every non-deleted subtask row, ordered `(parent_id, sort_order)` for the feature's
     * groupBy join. Done children are included (dropping them would skew n/m progress);
     * no day filter — the day axis lives on the parent, so filtering the parents drops
     * their children from the join naturally.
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
     * The non-deleted subtask rows of a single [parentId], in sibling run order — the
     * edit sheet's focused stream, decoupled from the whole-home re-emission.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id = :parentId AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    fun observeSubtasks(parentId: String): Flow<List<TaskEntity>>

    /** A single live row by [id], or null. One-shot read — reads that need reactivity return Flow. */
    @Query("SELECT * FROM tasks WHERE id = :id AND deleted_at IS NULL")
    suspend fun getTask(id: String): TaskEntity?

    /**
     * `MAX(planned_for)` strictly before [today], or null — the Revisit reference day.
     * "어제"는 달력상 하루 전이 아니라 마지막으로 활동한 날이다. Archived rows are excluded:
     * already dealt with, so they must not resurrect a Revisit.
     */
    @Query(
        """
        SELECT MAX(planned_for) FROM tasks
        WHERE parent_id IS NULL AND planned_for < :today
          AND status != 'archived' AND deleted_at IS NULL
        """,
    )
    suspend fun lastRecordDay(today: String): String?

    /**
     * Every top-level task assigned to [day], in the home's order. One-shot rather than
     * a [Flow]: Revisit renders a static snapshot of a finished day — nothing to stay
     * reactive to. Archived rows are excluded, as in [lastRecordDay].
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND planned_for = :day
          AND status != 'archived' AND deleted_at IS NULL
        ORDER BY CASE WHEN importance IS NULL THEN 4 ELSE importance END, sort_order
        """,
    )
    suspend fun getTasksPlannedFor(day: String): List<TaskEntity>

    /**
     * Insert-or-replace by the UUID PK. Returns [Unit] — with a String PK there is no
     * meaningful rowid; the caller already knows the id it generated.
     */
    @Upsert
    suspend fun upsert(task: TaskEntity)

    /**
     * Next gap-ordered `sort_order` slot among the siblings of [parentId] (`MAX + 1024`;
     * pass null for top-level tasks — `IS :parentId` NULL-matches). The MAX deliberately
     * includes soft-deleted rows so a freed slot is never reissued.
     */
    @Query(
        """
        SELECT COALESCE(MAX(sort_order), 0) + 1024 FROM tasks
        WHERE parent_id IS :parentId
        """,
    )
    suspend fun nextSortOrder(parentId: String?): Long

    /**
     * Partial update of the user-editable detail fields (title / memo / estimatedMinutes).
     * Every other column stays untouched — `importance` included, so an AI/server-supplied
     * value survives a user edit. Content edit: stamps both [editedAt] and [updatedAt].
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
     * Title-only rename (inline subtask editing) — deliberately narrower than
     * [updateDetails] so a row whose other fields the caller doesn't have in hand can
     * still be renamed safely. Content edit: stamps both `edited_at` and `updated_at`.
     */
    @Query("UPDATE tasks SET title = :title, edited_at = :editedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, editedAt: String, updatedAt: String)

    /**
     * Lifecycle status flip (lowercase 'active'|'done'|'archived'). Refreshes [updatedAt]
     * only — not a content edit, so `edited_at` is untouched.
     */
    @Query("UPDATE tasks SET status = :status, updated_at = :updatedAt WHERE id = :id")
    suspend fun setStatus(id: String, status: String, updatedAt: String)

    /**
     * 보관함 "되돌리기": back to `'active'` **and** re-stamps [plannedFor] — flipping only
     * the status would strand the row on its past day, invisible to both the home
     * (exact day match) and 보관함. Lifecycle change: `edited_at` stays untouched.
     */
    @Query(
        """
        UPDATE tasks
        SET status = 'active', planned_for = :plannedFor, updated_at = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun restore(id: String, plannedFor: String, updatedAt: String)

    /**
     * The rows [archiveStaleActive] would archive right now — read them before running it
     * when the caller needs the reset row by row (the bulk UPDATE yields a count, never
     * row identity, and an unread row is gone: nothing else records what was archived).
     *
     * **Its WHERE clause and [archiveStaleActive]'s are one predicate written twice and
     * must stay identical.** Change one without the other and rows split into
     * reported-but-not-archived / archived-in-silence — a divergence that surfaces only in
     * the data, never as a failure at the call site. `ORDER BY` belongs to this read alone;
     * only the WHERE clause is the shared contract.
     */
    @Query(
        """
        SELECT * FROM tasks
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for < :today AND deleted_at IS NULL
        ORDER BY sort_order
        """,
    )
    suspend fun getStaleActive(today: String): List<TaskEntity>

    /**
     * Revisit's day-reset step: bulk-archives every still-active top-level task planned
     * before [today]. Done rows stay done in their day's record; `planned_for` is
     * preserved. Lifecycle change: refreshes [updatedAt] only, `edited_at` untouched.
     *
     * Selects the same rows as [getStaleActive] — keep the two WHERE clauses in step.
     */
    @Query(
        """
        UPDATE tasks SET status = 'archived', updated_at = :updatedAt
        WHERE parent_id IS NULL AND status = 'active'
          AND planned_for < :today AND deleted_at IS NULL
        """,
    )
    suspend fun archiveStaleActive(today: String, updatedAt: String)

    /**
     * Soft delete: stamps [deletedAt] (and [updatedAt]) — the row stays and every read
     * filters it out. Hard DELETE is forbidden; the one exception is [deleteAll].
     */
    @Query("UPDATE tasks SET deleted_at = :deletedAt, updated_at = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String, updatedAt: String)

    /**
     * Hard-deletes every row — the on-device wipe after a successful account deletion,
     * and the one documented exception to soft delete: with the server-side account gone
     * there is nothing to reconcile tombstones against, and keeping them would leave the
     * user's task titles on the device they asked to erase. Per-row deletion stays
     * [softDelete]; not for "clear the list" UX.
     */
    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}
