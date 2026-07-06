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
 * "↳ 다음" row. Splitting into separate Flows (rather than one @Relation graph) keeps
 * each query trivial to `combine` in the Repository and avoids loading child rows the
 * home screen never displays.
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

    @Upsert
    suspend fun upsert(todo: TodoEntity): Long

    /** Change a single row's lifecycle status ("ACTIVE"|"DONE"|"ARCHIVED"). */
    @Query("UPDATE todos SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)
}
