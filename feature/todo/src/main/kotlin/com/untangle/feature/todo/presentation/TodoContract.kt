package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.SyncError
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
     * @param archived archived parents (the collapsed "나중에" section).
     * @param isLoading true until the first Room emission arrives.
     * @param activeExpanded whether the "할 일" section is expanded (default open).
     * @param doneExpanded whether the "완료" section is expanded (default collapsed).
     * @param archivedExpanded whether the "나중에" section is expanded (default collapsed).
     * @param isAddSheetOpen whether the manual-add ("할 일 입력") sheet is shown.
     * @param isOverflowMenuOpen whether the header overflow (⋯) menu is shown.
     * @param optionsTarget the active todo whose long-press options sheet is open, or `null`.
     *   Folding visibility + argument into one nullable field makes a "sheet closed but a target
     *   lingers" state unrepresentable.
     * @param expandedIds ids of the active cards whose inline subtask list is expanded (§4-B
     *   follow-up ② — chevron toggle). Presentation-only, never persisted.
     * @param editTargetId id of the todo whose edit sheet (§4-B follow-up ③) is open, or `null`.
     *   An **id**, not a [Todo] snapshot — the sheet resolves [editTarget] from the live sections
     *   on every Room re-emission, so subtask adds/toggles refresh while the sheet stays open.
     * @param syncError the last **cold-worthy** remote-sync failure classification, or `null` when
     *   the last sync succeeded, none has run, or the failure was offline [#77, #83]. Drives the
     *   **cold** full-screen error view — but only when there is also no cached data to show
     *   ([isEmpty]); when cached todos exist the error is a transient snackbar instead and the list
     *   stays visible (offline-first). [SyncError.OFFLINE] is never stored here (it is a warm-only
     *   snackbar — the offline-first home works without a network); only server/auth/unknown land
     *   here. See [TodoViewModel.runSync].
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
        val expandedIds: Set<Long> = emptySet(),
        val editTargetId: Long? = null,
        val syncError: SyncError? = null,
    ) : BaseContract.State {

        /** True when there is nothing at all to show (drives the empty-state copy). */
        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty() && archived.isEmpty()

        /**
         * The live todo behind the open edit sheet, resolved by [editTargetId] across all three
         * sections (an edit-sheet check toggle may move it between 할 일↔완료 without closing the
         * sheet). `null` when no sheet is open — or when the target vanished (deleted), which
         * makes the sheet dismiss itself.
         */
        val editTarget: Todo?
            get() = editTargetId?.let { id ->
                active.firstOrNull { it.id == id }
                    ?: done.firstOrNull { it.id == id }
                    ?: archived.firstOrNull { it.id == id }
            }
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

        /** Collapse/expand the "나중에" section. */
        data object ToggleArchivedSection : Intent

        /** Open the manual-add ("할 일 입력") sheet (header + or section +). */
        data object OpenAddSheet : Intent

        /** Dismiss the manual-add sheet. */
        data object CloseAddSheet : Intent

        /**
         * Submit the manual-add sheet (send button / IME) — inserts immediately (§2, AI-free)
         * with the sheet's picked [importance]/[estimatedMinutes] and closes the sheet (§4-C ③).
         */
        data class SubmitNewTodo(
            val title: String,
            val importance: Importance,
            val estimatedMinutes: Int?,
        ) : Intent

        /**
         * Manual-add sheet [⋯] — insert the draft immediately (with picked [importance]/
         * [estimatedMinutes]) and hand off to that new todo's edit sheet (§4-C ③). A blank draft
         * is ignored (the screen only sends this when the title is non-blank).
         */
        data class AddThenEdit(
            val title: String,
            val importance: Importance,
            val estimatedMinutes: Int?,
        ) : Intent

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

        /**
         * Cold error/offline view "다시 시도" tapped [#77] — re-runs the same remote → Room sync
         * the init block runs, dispatching [Event.SyncFailed] / [Event.SyncSucceeded] on the result.
         */
        data object RetrySync : Intent

        /** Card progress-row chevron tapped — expand/collapse the inline subtask list (§4-B ②). */
        data class ToggleExpand(val id: Long) : Intent

        /** Subtask check tapped (inline expand or edit sheet) — flips ACTIVE↔DONE (persisted). */
        data class ToggleSubtask(val subtask: Subtask) : Intent

        /** Options sheet "수정" — close the options sheet and open the edit sheet (§4-B ③). */
        data object EditTarget : Intent

        /** Dismiss the edit sheet (X / scrim) — edits are already persisted, nothing to save. */
        data object CloseEdit : Intent

        /**
         * An edit-sheet field changed — persist immediately (즉시 반영, §4-B ③). Carries the
         * sheet's full current draft (all four editable fields) so the partial update never
         * regresses a sibling field.
         */
        data class UpdateDetails(
            val id: Long,
            val title: String,
            val memo: String?,
            val importance: Importance,
            val estimatedMinutes: Int?,
        ) : Intent

        /** Edit sheet [+ 하위 작업 추가] submitted — inserts a subtask under the edit target. */
        data class AddSubtask(val title: String) : Intent

        /** Edit sheet [할 일 쪼개기] — open the Chat 쪼개기 overlay with this todo as context (§5 (b), picker skipped). */
        data object SplitTodo : Intent

        /** Edit sheet ⋯ menu "보관" — archive the edit target and close the sheet. */
        data object ArchiveFromEdit : Intent

        /** Edit sheet ⋯ menu "삭제" — delete the edit target and close the sheet. */
        data object DeleteFromEdit : Intent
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

        /** The "나중에" section expand/collapse flipped. */
        data object ArchivedSectionToggled : Event

        /** The manual-add ("할 일 입력") sheet opened. */
        data object AddSheetOpened : Event

        /** The manual-add sheet closed (dismiss / submit). */
        data object AddSheetClosed : Event

        /** The header overflow (⋯) menu opened. */
        data object OverflowMenuOpened : Event

        /** The header overflow menu closed (dismiss / auto-classify / settings). */
        data object OverflowMenuClosed : Event

        /** A card's inline subtask list expand/collapse flipped (§4-B ②). */
        data class ExpandToggled(val id: Long) : Event

        /** The edit sheet opened for the todo with [id] (§4-B ③). */
        data class EditOpened(val id: Long) : Event

        /** The edit sheet closed (dismiss / archive / delete acted). */
        data object EditClosed : Event

        /**
         * A remote → Room sync failed with [error] [#77]. Always stored in `state.syncError`; the
         * cold error view (empty + this non-null) or a transient snackbar (warm) is decided by the
         * ViewModel, not this reduce.
         */
        data class SyncFailed(val error: SyncError) : Event

        /** A remote → Room sync completed (init or retry) — clears any lingering `syncError` [#77]. */
        data object SyncSucceeded : Event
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
