package com.untangle.core.database.model

/**
 * Read-only projection returned by [com.untangle.core.database.dao.TodoDao.observeSubtaskProgress]:
 * one row per parent that has at least one subtask, carrying the aggregate the home
 * card needs (progress fraction + the "↳ 다음" row, REQ-TD-6).
 *
 * Not an `@Entity` — a plain POJO Room fills by column name from the aggregate query.
 * Public so feature:todo's Repository can join it (keyed by [parentId]) against the
 * parent list in its `data/` layer. Parents with no subtasks simply have no row here.
 */
data class SubtaskProgress(
    /** The parent task's [TodoEntity.id]. */
    val parentId: Long,
    /** Total number of subtasks under this parent (any status). */
    val totalCount: Int,
    /** Number of subtasks whose status is DONE. */
    val doneCount: Int,
    /** Title of the first still-ACTIVE subtask (lowest id); null when none remain active. */
    val nextTitle: String?,
)
