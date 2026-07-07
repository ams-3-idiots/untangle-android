package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.model.TodoHome

/**
 * MVI contract for the "할 일"(홈) screen (TEA-295) — State, Intent and one-shot SideEffect
 * unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.todo.TodoRoute] is public.
 */
internal interface TodoContract {

    /**
     * Immutable snapshot the home screen renders from.
     *
     * @param active active parents, already importance high→low (the "할 일" section).
     * @param done completed parents (the collapsed "완료" section).
     * @param archived archived parents (the collapsed "보관함" section).
     * @param isLoading true until the first Room emission arrives.
     * @param activeExpanded whether the "할 일" section is expanded (default open).
     * @param doneExpanded whether the "완료" section is expanded (default collapsed).
     * @param archivedExpanded whether the "보관함" section is expanded (default collapsed).
     * @param isAddSheetOpen whether the manual-add ("할 일 입력") sheet is shown.
     * @param isOverflowMenuOpen whether the header overflow (⋯) menu is shown.
     * @param optionsTarget the active todo whose long-press options sheet is open, or `null`.
     *   Folding visibility + argument into one nullable field makes a "sheet closed but a target
     *   lingers" state unrepresentable.
     */
    data class State(
        val active: List<Todo> = emptyList(),
        val done: List<Todo> = emptyList(),
        val archived: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
        val activeExpanded: Boolean = true,
        val doneExpanded: Boolean = false,
        val archivedExpanded: Boolean = false,
        val isAddSheetOpen: Boolean = false,
        val isOverflowMenuOpen: Boolean = false,
        val optionsTarget: Todo? = null,
    ) : BaseContract.State {

        /** True when there is nothing at all to show (drives the empty-state copy). */
        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty() && archived.isEmpty()
    }

    /** User/system inputs for the home screen. */
    sealed interface Intent : BaseContract.Intent {

        /** Card check-circle tapped — flips ACTIVE↔DONE (persisted). */
        data class ToggleDone(val todo: Todo) : Intent

        /** Active card long-pressed — opens the {보관, 삭제} options sheet for [todo]. */
        data class LongPress(val todo: Todo) : Intent

        /** Dismiss the options sheet without acting. */
        data object CloseOptions : Intent

        /** Options sheet "보관" — archive the sheet's target (persisted). */
        data object ArchiveTarget : Intent

        /** Options sheet "삭제" — delete the sheet's target (persisted). */
        data object DeleteTarget : Intent

        /** Archived card tapped — restore it to the active list (REQ-ED-3, persisted). */
        data class RestoreArchived(val todo: Todo) : Intent

        /** Collapse/expand the "할 일" section. */
        data object ToggleActiveSection : Intent

        /** Collapse/expand the "완료" section. */
        data object ToggleDoneSection : Intent

        /** Collapse/expand the "보관함" section. */
        data object ToggleArchivedSection : Intent

        /** Open the manual-add ("할 일 입력") sheet (header + or section +). */
        data object OpenAddSheet : Intent

        /** Dismiss the manual-add sheet. */
        data object CloseAddSheet : Intent

        /** Submit the manual-add sheet — inserts immediately (§2, AI-free) and closes the sheet. */
        data class SubmitNewTodo(val title: String, val estimatedMinutes: Int?) : Intent

        /** Open the header overflow (⋯) menu. */
        data object OpenOverflowMenu : Intent

        /** Dismiss the header overflow menu. */
        data object CloseOverflowMenu : Intent

        /** Overflow "우선순위 자동 분류" — not built yet, shows a "준비 중" snackbar. */
        data object AutoClassify : Intent

        /** Overflow "설정" — not built yet, shows a "준비 중" snackbar. */
        data object OpenSettings : Intent

        /** FAB tapped — open a fresh AI chat overlay (no context). */
        data object OpenChatFab : Intent
    }

    /**
     * Reducer events — the "already happened" facts [TodoViewModel.reduce] turns into the next
     * [State]. Every state transition of the home screen is declared here and applied only through
     * `dispatch`; nothing else mutates `uiState`. Names are past-tense facts, not commands.
     */
    sealed interface Event : BaseContract.ReducerEvent {

        /** A fresh home aggregate arrived from Room (the SSOT Flow re-emitted). */
        data class HomeLoaded(val home: TodoHome) : Event

        /** The long-press options sheet opened for [todo]. */
        data class OptionsOpened(val todo: Todo) : Event

        /** The options sheet closed (dismiss / archive / delete acted). */
        data object OptionsClosed : Event

        /** The "할 일" section expand/collapse flipped. */
        data object ActiveSectionToggled : Event

        /** The "완료" section expand/collapse flipped. */
        data object DoneSectionToggled : Event

        /** The "보관함" section expand/collapse flipped. */
        data object ArchivedSectionToggled : Event

        /** The manual-add ("할 일 입력") sheet opened. */
        data object AddSheetOpened : Event

        /** The manual-add sheet closed (dismiss / submit). */
        data object AddSheetClosed : Event

        /** The header overflow (⋯) menu opened. */
        data object OverflowMenuOpened : Event

        /** The header overflow menu closed (dismiss / auto-classify / settings). */
        data object OverflowMenuClosed : Event
    }

    /** One-shot effects (navigation, snackbar) collected once by the Route. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /**
         * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
         * the feature never references another feature's types.
         */
        data class Navigate(val key: NavKey) : SideEffect

        /**
         * One-shot user notice (snackbar). Used for the remote-sync failure path
         * ([TEA-256] 예시/데모) and the "준비 중" placeholders (auto-classify / settings).
         */
        data class ShowMessage(val message: String) : SideEffect
    }
}
