package com.untangle.feature.todo.presentation.component

import com.untangle.feature.todo.domain.model.todo.Subtask

/**
 * A parent todo's subtask roll-up, **derived in presentation** (TEA-295, spec §3 rows 3–4). Moved
 * out of `domain/` in #108: progress is a view concern, so the domain [Subtask] list stays the
 * single source and the card/edit-sheet compute the "n/m" + bar from it here — the repository no
 * longer joins an aggregate.
 *
 * @param done number of subtasks completed.
 * @param total number of subtasks in total (always ≥ 1 when this object is present; a parent with
 *   no subtasks yields `null` from [progress]).
 */
internal data class SubtaskProgress(
    val done: Int,
    val total: Int,
) {
    /** Fill fraction in `0f..1f` for the progress bar. */
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/**
 * Rolls this parent's [Subtask] list up into a [SubtaskProgress], or `null` when the parent has no
 * subtasks (the card then shows a lean time-only row instead of the progress row). Done children
 * are counted, matching the expanded list (struck-through rows stay listed).
 */
internal fun List<Subtask>.progress(): SubtaskProgress? =
    if (isEmpty()) null else SubtaskProgress(done = count { it.isDone }, total = size)

/**
 * Title of the first still-active subtask — drives the "다음 작업 ▸ {next}" row (REQ-TD-6, spec §3
 * row 4); `null` when every subtask is done (or there are none).
 */
internal fun List<Subtask>.nextActiveTitle(): String? =
    firstOrNull { !it.isDone }?.title
