package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.SubtaskProgress
import com.untangle.core.database.model.TodoEntity
import kotlinx.coroutines.flow.Flow

/**
 * Local datasource for todos. Follows the module's offline-first contract:
 *  - reads return reactive [Flow] (Room is the single source of truth),
 *  - writes are `suspend`.
 *
 * The home screen (spec §1) is fed by three top-level section streams
 * ([observeActive]/[observeDone]/[observeArchived], each **parents only**, i.e.
 * `parentId IS NULL`) plus one aggregate stream ([observeSubtaskProgress]) that the
 * feature's Repository joins by `parentId` to render each card's progress and the
 * "↳ 다음" row. Actual child **rows** (for the home card's inline expand and the edit
 * sheet's subtask list) come from [observeSubtasks] — the section streams stay
 * parents-only. Splitting into separate Flows (rather than one @Relation graph) keeps
 * each query trivial to `combine` in the Repository.
 *
 * Importance is stored as the enum `name` ("HIGH"|"MEDIUM"|"LOW"), whose lexicographic
 * order is NOT importance order, so [observeActive] sorts via an explicit `CASE`
 * (HIGH→MEDIUM→LOW), tie-broken by `id` (insertion order). The status/importance string
 * literals below are the canonical stored values the feature's enums must mirror.
 *
 * Public so it can be provided by Hilt and consumed by feature:todo's Repository,
 * which composes this DAO and maps Entity↔domain (ACL) in its own `data/` package.
 */
@Dao
interface TodoDao {

    /** Active top-level tasks, importance high→low then insertion order. */
    @Query(
        """
        SELECT * FROM todos
        WHERE parentId IS NULL AND status = 'ACTIVE'
        ORDER BY CASE importance
            WHEN 'HIGH' THEN 0
            WHEN 'MEDIUM' THEN 1
            WHEN 'LOW' THEN 2
            ELSE 3
        END, id
        """,
    )
    fun observeActive(): Flow<List<TodoEntity>>

    /** Completed top-level tasks (the "완료" section), oldest→newest by id. */
    @Query(
        """
        SELECT * FROM todos
        WHERE parentId IS NULL AND status = 'DONE'
        ORDER BY id
        """,
    )
    fun observeDone(): Flow<List<TodoEntity>>

    /** Archived top-level tasks (the "보관함" section), oldest→newest by id. */
    @Query(
        """
        SELECT * FROM todos
        WHERE parentId IS NULL AND status = 'ARCHIVED'
        ORDER BY id
        """,
    )
    fun observeArchived(): Flow<List<TodoEntity>>

    /**
     * One [SubtaskProgress] row per parent that has ≥1 subtask: total/done counts plus
     * the first still-ACTIVE subtask title (lowest id) for the "↳ 다음" row. Parents
     * with no subtasks yield no row (the Repository treats a missing key as "no subtasks").
     */
    @Query(
        """
        SELECT
            parentId AS parentId,
            COUNT(*) AS totalCount,
            IFNULL(SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END), 0) AS doneCount,
            (
                SELECT child.title FROM todos AS child
                WHERE child.parentId = todos.parentId AND child.status = 'ACTIVE'
                ORDER BY child.id LIMIT 1
            ) AS nextTitle
        FROM todos
        WHERE parentId IS NOT NULL
        GROUP BY parentId
        """,
    )
    fun observeSubtaskProgress(): Flow<List<SubtaskProgress>>

    /**
     * Every subtask **row** (`parentId IS NOT NULL`) across all parents, ordered by
     * `(parentId, id)` so the Repository can `groupBy { it.parentId }` into id-ordered
     * lists and attach them to each parent's home item (the card's inline expand). No
     * status filter — the returned set matches what [observeSubtaskProgress] aggregates,
     * so the expanded list and the "n/m" progress stay consistent (done children render
     * struck-through, they are not dropped). This is the stream consumer (a) — the home
     * join across **all** parents — which a parameterized query cannot serve cleanly.
     */
    @Query(
        """
        SELECT * FROM todos
        WHERE parentId IS NOT NULL
        ORDER BY parentId, id
        """,
    )
    fun observeSubtasks(): Flow<List<TodoEntity>>

    /**
     * The subtask rows of a single [parentId], id-ordered (§5: array order = run order).
     * Consumer (b) — the edit sheet's focused, decoupled stream so add-subtask / check
     * toggles reflect responsively without depending on the whole-app home re-emission.
     * Overload of [observeSubtasks]; Room dispatches on signature.
     */
    @Query(
        """
        SELECT * FROM todos
        WHERE parentId = :parentId
        ORDER BY id
        """,
    )
    fun observeSubtasks(parentId: Long): Flow<List<TodoEntity>>

    /**
     * A single row by [id], or null if it doesn't exist. Suspend one-shot read (not a Flow):
     * consumed by feature:chat's Split-with-context path (§5 (b)) to resolve the target task's
     * title for the context card. Mirrors the existing suspend-write convention; reads that need
     * reactivity still return Flow.
     */
    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun getTodo(id: Long): TodoEntity?

    @Upsert
    suspend fun upsert(todo: TodoEntity): Long

    /**
     * Partial update of the user-editable detail fields for the edit sheet
     * (title / memo / importance / estimatedMinutes). Deliberately does NOT touch
     * [TodoEntity.status], [TodoEntity.raw] or [TodoEntity.parentId], so lifecycle
     * state and the non-destructive AI original survive an edit even when the feature's
     * domain model doesn't carry them — avoiding the whole-row-replace footgun of
     * `@Upsert` fed by a lossy domain→Entity mapping. `importance` is the enum `name`
     * String ("HIGH"|"MEDIUM"|"LOW"), same convention as the rest of this DAO.
     */
    @Query(
        """
        UPDATE todos
        SET title = :title, memo = :memo, importance = :importance, estimatedMinutes = :estimatedMinutes
        WHERE id = :id
        """,
    )
    suspend fun updateDetails(
        id: Long,
        title: String,
        memo: String?,
        importance: String,
        estimatedMinutes: Int?,
    )

    /** Change a single row's lifecycle status ("ACTIVE"|"DONE"|"ARCHIVED"). */
    @Query("UPDATE todos SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)
}
