package com.untangle.feature.todo.domain.model.todo

/**
 * A parent todo's subtask roll-up as the home card renders it (TEA-295, spec §3 rows 3–4).
 * Pure domain value — the `data/repository/` layer builds it from core:database's aggregate
 * projection (`SubtaskProgress` POJO joined by `parentId`), so the persistence shape never
 * leaks past `data/repository/`.
 *
 * @param done number of subtasks completed.
 * @param total number of subtasks in total (always ≥ 1 when this object is present; a parent
 *   with no subtasks carries `null` on [Todo.subtaskProgress]).
 */
internal data class SubtaskProgress(
    val done: Int,
    val total: Int,
) {
    /** Fill fraction in `0f..1f` for the progress bar. */
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}
