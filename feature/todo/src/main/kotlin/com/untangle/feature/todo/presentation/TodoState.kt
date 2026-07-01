package com.untangle.feature.todo.presentation

import com.untangle.core.model.Priority
import com.untangle.core.model.Todo
import com.untangle.core.common.base.BaseContract

/**
 * Immutable snapshot the Today (오늘) screen renders from.
 *
 * @param groups todos bucketed by [Priority] in P1->P4 order (from the grouping use case).
 * @param isLoading true until the first Room emission arrives.
 * @param sheetTarget the todo whose long-press options sheet is open, or `null` when
 *   the sheet is closed. Folding visibility + argument into one nullable field makes a
 *   "sheet closed but a target lingers" state unrepresentable.
 *
 * Stays `internal` (vertical slice).
 */
internal data class TodoState(
    val groups: Map<Priority, List<Todo>> = emptyMap(),
    val isLoading: Boolean = true,
    val sheetTarget: Todo? = null,
) : BaseContract.State {

    /** Whether the options bottom sheet is shown — derived from [sheetTarget]. */
    val isSheetOpen: Boolean get() = sheetTarget != null
}
