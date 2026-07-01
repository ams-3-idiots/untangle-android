package com.untangle.feature.todo.presentation

import com.untangle.core.model.Todo
import com.untangle.core.common.base.BaseContract

/**
 * User/system inputs for the Today (오늘) screen. Stays `internal` (vertical slice).
 */
internal sealed interface TodoIntent : BaseContract.Intent {

    /** Check circle tapped — flips the todo's done flag (persisted). */
    data class ToggleDone(val todo: Todo) : TodoIntent

    /** Row long-pressed — opens the options bottom sheet for [todo]. */
    data class LongPress(val todo: Todo) : TodoIntent

    /** Dismiss the options sheet without acting. */
    data object CloseSheet : TodoIntent

    /** Sheet: "할 일 쪼개기" — open the AI chat overlay with this todo as context. */
    data object SheetSplit : TodoIntent

    /** Sheet: "할 일 수정" — edit placeholder; just closes the sheet for now. */
    data object SheetEdit : TodoIntent

    /** Sheet: "할 일 삭제" — delete the sheet's target todo (persisted). */
    data object SheetDelete : TodoIntent

    /** FAB tapped — open a fresh AI chat overlay (no context). */
    data object OpenChatFab : TodoIntent
}
