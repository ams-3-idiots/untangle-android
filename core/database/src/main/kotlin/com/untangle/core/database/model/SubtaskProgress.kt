package com.untangle.core.database.model

/**
 * Read-only projection returned by [com.untangle.core.database.dao.TaskDao.observeSubtaskProgress]:
 * one row per parent that has at least one (non-deleted) subtask, carrying the aggregate
 * the home card needs (progress fraction + the "↳ 다음" row, REQ-TD-6).
 *
 * Not an `@Entity` — a plain POJO Room fills by column name from the aggregate query.
 * Public so the consuming feature's Repository can join it (keyed by [parentId]) against
 * the parent list in its `data/` layer. Parents with no subtasks simply have no row here.
 * Soft-deleted subtasks are excluded from both counts and [nextTitle].
 */
data class SubtaskProgress(
    /** The parent task's [TaskEntity.id] (UUID string). */
    val parentId: String,
    /** Total number of non-deleted subtasks under this parent (any status). */
    val totalCount: Int,
    /** Number of non-deleted subtasks whose status is 'done'. */
    val doneCount: Int,
    /** Title of the first still-'active' subtask (lowest sort_order); null when none remain active. */
    val nextTitle: String?,
)
