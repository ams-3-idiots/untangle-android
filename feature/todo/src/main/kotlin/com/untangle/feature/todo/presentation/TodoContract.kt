package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.Priority
import com.untangle.feature.todo.domain.model.Todo

/**
 * MVI contract for the Today (오늘) screen — State, Intent and one-shot SideEffect unified
 * in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.todo.TodoRoute] is public.
 */
internal interface TodoContract {

    /**
     * Immutable snapshot the Today screen renders from.
     *
     * @param groups todos bucketed by [Priority] in P1->P4 order (from the grouping use case).
     * @param isLoading true until the first Room emission arrives.
     * @param sheetTarget the todo whose long-press options sheet is open, or `null` when the
     *   sheet is closed. Folding visibility + argument into one nullable field makes a
     *   "sheet closed but a target lingers" state unrepresentable.
     */
    data class State(
        val groups: Map<Priority, List<Todo>> = emptyMap(),
        val isLoading: Boolean = true,
        val sheetTarget: Todo? = null,
    ) : BaseContract.State {

        /** Whether the options bottom sheet is shown — derived from [sheetTarget]. */
        val isSheetOpen: Boolean get() = sheetTarget != null
    }

    /** User/system inputs for the Today screen. */
    sealed interface Intent : BaseContract.Intent {

        /** Check circle tapped — flips the todo's done flag (persisted). */
        data class ToggleDone(val todo: Todo) : Intent

        /** Row long-pressed — opens the options bottom sheet for [todo]. */
        data class LongPress(val todo: Todo) : Intent

        /** Dismiss the options sheet without acting. */
        data object CloseSheet : Intent

        /** Sheet: "할 일 쪼개기" — open the AI chat overlay with this todo as context. */
        data object SheetSplit : Intent

        /** Sheet: "할 일 수정" — edit placeholder; just closes the sheet for now. */
        data object SheetEdit : Intent

        /** Sheet: "할 일 삭제" — delete the sheet's target todo (persisted). */
        data object SheetDelete : Intent

        /** FAB tapped — open a fresh AI chat overlay (no context). */
        data object OpenChatFab : Intent
    }

    /** One-shot effects (navigation, ...) collected once by the Route. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /**
         * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
         * the feature never references another feature's types.
         */
        data class Navigate(val key: NavKey) : SideEffect

        /**
         * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정.
         *
         * One-shot user notice (snackbar) — currently only the remote-sync failure path
         * emits it, with the already-translated user copy. Success is deliberately silent:
         * refreshed todos arrive through the Room Flow (offline-first).
         */
        data class ShowMessage(val message: String) : SideEffect
    }
}
