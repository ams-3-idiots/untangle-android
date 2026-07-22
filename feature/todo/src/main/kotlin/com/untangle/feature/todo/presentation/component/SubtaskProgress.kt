package com.untangle.feature.todo.presentation.component

import com.untangle.feature.todo.domain.model.todo.Subtask

/**
 * A parent todo's subtask roll-up, **derived in presentation** (TEA-295, spec §3 rows 3–4). Moved
 * out of `domain/` in #108: progress is a view concern, so the domain [Subtask] list stays the
 * single source and the card/edit-sheet compute the "n/m" roll-up from it here — the repository no
 * longer joins an aggregate. The home card renders it as the 🔗 chain count (#133 dropped the bar);
 * [fraction] still drives the detail sheet's bar.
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
 * subtasks (the card then shows a lean time-only row — #133 분기 (B)). Done children are counted,
 * so "2/5" reads against the full child list even though the card only lists the 미완료 rows.
 */
internal fun List<Subtask>.progress(): SubtaskProgress? =
    if (isEmpty()) null else SubtaskProgress(done = count { it.isDone }, total = size)
