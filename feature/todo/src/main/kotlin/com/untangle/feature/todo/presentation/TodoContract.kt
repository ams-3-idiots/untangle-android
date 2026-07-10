package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

/**
 * The four collapsible home sections (#99). The active list is bucketed by [Importance] into three
 * importance sections (a **presentation grouping** — the DAO already hands back active tasks sorted
 * importance high→low), plus the completed "완료" section that stays on home (사용자 결정):
 *  - [NOW]   "지금 할 일"  — High importance, **expanded by default**.
 *  - [NEXT]  "이어서 할 일" — Medium importance, collapsed by default.
 *  - [LATER] "나중에 할 일" — Low importance, collapsed by default.
 *  - [DONE]  "완료"        — completed tasks, collapsed by default.
 *
 * Archived tasks are NOT a home section — they live on the separate 보관함 page (#99).
 */
internal enum class HomeSection { NOW, NEXT, LATER, DONE }

/**
 * MVI contract for the "할 일"(홈) screen (TEA-295, home IA overhaul #99) — State, Intent and
 * one-shot SideEffect unified in a single file. Stays `internal` (vertical slice); only
 * [com.untangle.feature.todo.TodoRoute] is public.
 */
internal interface TodoContract {

    /**
     * Immutable snapshot the home screen renders from.
     *
     * @param active active parents, already importance high→low (bucketed into the 지금/이어서/
     *   나중에 할 일 sections in presentation via [now]/[next]/[later]).
     * @param done completed parents (the collapsed "완료" section).
     * @param isLoading true until the first Room emission arrives.
     * @param expandedSections which of the four [HomeSection]s are currently expanded — defaults to
     *   just [HomeSection.NOW] ("지금 할 일" 펼침 기본, others 접힘 기본, #99).
     * @param isAddSheetOpen whether the manual-add ("할 일 입력") sheet is shown.
     * @param isMenuOpen whether the header hamburger (≡) menu {보관함, 설정} is shown.
     * @param optionsTarget the active todo whose long-press/tap options sheet is open, or `null`.
     *   Folding visibility + argument into one nullable field makes a "sheet closed but a target
     *   lingers" state unrepresentable.
     * @param expandedIds ids of the active cards whose inline subtask list is expanded (§4-B
     *   follow-up ② — chevron toggle). Presentation-only, never persisted.
     * @param editTargetId id of the todo whose edit sheet (§4-B follow-up ③) is open, or `null`.
     *   An **id**, not a [Todo] snapshot — the sheet resolves [editTarget] from the live sections
     *   on every Room re-emission, so subtask adds/toggles refresh while the sheet stays open.
     */
    data class State(
        val active: List<Todo> = emptyList(),
        val done: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
        val expandedSections: Set<HomeSection> = setOf(HomeSection.NOW),
        val isAddSheetOpen: Boolean = false,
        val isMenuOpen: Boolean = false,
        val optionsTarget: Todo? = null,
        val expandedIds: Set<String> = emptySet(),
        val editTargetId: String? = null,
    ) : BaseContract.State {

        /** "지금 할 일" — High importance active tasks (order preserved from [active]). */
        val now: List<Todo> get() = active.filter { it.importance == Importance.HIGH }

        /** "이어서 할 일" — Medium importance active tasks. */
        val next: List<Todo> get() = active.filter { it.importance == Importance.MEDIUM }

        /** "나중에 할 일" — Low importance active tasks. */
        val later: List<Todo> get() = active.filter { it.importance == Importance.LOW }

        /** True when there is nothing at all to show on home (drives the header + empty-state copy). */
        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty()

        /**
         * The live todo behind the open edit sheet, resolved by [editTargetId] across the two home
         * sections (an edit-sheet check toggle may move it 할 일↔완료 without closing the sheet).
         * `null` when no sheet is open — or when the target vanished (archived/deleted), which makes
         * the sheet dismiss itself.
         */
        val editTarget: Todo?
            get() = editTargetId?.let { id ->
                active.firstOrNull { it.id == id } ?: done.firstOrNull { it.id == id }
            }
    }

    /** User/system inputs for the home screen. */
    sealed interface Intent : BaseContract.Intent {

        /** Card check-circle tapped — flips ACTIVE↔DONE (persisted). */
        data class ToggleDone(val todo: Todo) : Intent

        /** Active card tapped or long-pressed — opens the {수정, 나중으로, 삭제} options sheet for [todo]. */
        data class LongPress(val todo: Todo) : Intent

        /** Dismiss the options sheet without acting. */
        data object CloseOptions : Intent

        /** Options sheet "나중으로" — archive the sheet's target (persisted, moves it to 보관함). */
        data object ArchiveTarget : Intent

        /** Options sheet "삭제" — delete the sheet's target (persisted). */
        data object DeleteTarget : Intent

        /** Collapse/expand one of the four home [section]s. */
        data class ToggleSection(val section: HomeSection) : Intent

        /** Open the manual-add ("할 일 입력") sheet (header +). */
        data object OpenAddSheet : Intent

        /** Dismiss the manual-add sheet. */
        data object CloseAddSheet : Intent

        /**
         * Submit the manual-add sheet (send button / IME) — inserts immediately (§2, AI-free)
         * with the sheet's picked [importance]/[estimatedMinutes] and optional [memo], then closes
         * the sheet (§4-C ③).
         */
        data class SubmitNewTodo(
            val title: String,
            val importance: Importance,
            val estimatedMinutes: Int?,
            val memo: String?,
        ) : Intent

        /**
         * Manual-add sheet [⋯] — insert the draft immediately (with picked [importance]/
         * [estimatedMinutes] and optional [memo]) and hand off to that new todo's edit sheet
         * (§4-C ③). A blank draft is ignored (the screen only sends this when the title is non-blank).
         */
        data class AddThenEdit(
            val title: String,
            val importance: Importance,
            val estimatedMinutes: Int?,
            val memo: String?,
        ) : Intent

        /** Open the header hamburger (≡) menu {보관함, 설정}. */
        data object OpenMenu : Intent

        /** Dismiss the header hamburger menu. */
        data object CloseMenu : Intent

        /** Hamburger "보관함" — navigate to the archive page ([com.untangle.core.navigation.ArchiveRoute]). */
        data object OpenArchive : Intent

        /** Hamburger "설정" — navigate to the settings page ([com.untangle.core.navigation.SettingsRoute], #91). */
        data object OpenSettings : Intent

        /** FAB tapped — open a fresh AI chat overlay (no context). */
        data object OpenChatFab : Intent

        /** Card progress-row chevron tapped — expand/collapse the inline subtask list (§4-B ②). */
        data class ToggleExpand(val id: String) : Intent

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
            val id: String,
            val title: String,
            val memo: String?,
            val importance: Importance,
            val estimatedMinutes: Int?,
        ) : Intent

        /** Edit sheet [+ 하위 작업 추가] submitted — inserts a subtask under the edit target. */
        data class AddSubtask(val title: String) : Intent

        /** Edit sheet [할 일 쪼개기] — open the Chat 쪼개기 overlay with this todo as context (§5 (b), picker skipped). */
        data object SplitTodo : Intent

        /** Edit sheet ⋯ menu "나중으로" — archive the edit target and close the sheet. */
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

        /** The long-press/tap options sheet opened for [todo]. */
        data class OptionsOpened(val todo: Todo) : Event

        /** The options sheet closed (dismiss / archive / delete acted). */
        data object OptionsClosed : Event

        /** One home [section]'s expand/collapse flipped. */
        data class SectionToggled(val section: HomeSection) : Event

        /** The manual-add ("할 일 입력") sheet opened. */
        data object AddSheetOpened : Event

        /** The manual-add sheet closed (dismiss / submit). */
        data object AddSheetClosed : Event

        /** The header hamburger (≡) menu opened. */
        data object MenuOpened : Event

        /** The header hamburger menu closed (dismiss / archive / settings). */
        data object MenuClosed : Event

        /** A card's inline subtask list expand/collapse flipped (§4-B ②). */
        data class ExpandToggled(val id: String) : Event

        /** The edit sheet opened for the todo with [id] (§4-B ③). */
        data class EditOpened(val id: String) : Event

        /** The edit sheet closed (dismiss / archive / delete acted). */
        data object EditClosed : Event
    }

    /** One-shot effects (navigation, snackbar) collected once by the Route. */
    sealed interface SideEffect : BaseContract.SideEffect {

        /**
         * Ask the host to navigate. Carries only a neutral core:navigation [NavKey] —
         * the feature never references another feature's types.
         */
        data class Navigate(val key: NavKey) : SideEffect

        /**
         * One-shot user notice (snackbar) — routed to the app-owned host via `onShowSnackbar`
         * (handled by [com.untangle.feature.todo.TodoRoute]). Kept as a general-purpose notice
         * seam for "준비 중" style placeholders.
         */
        data class ShowMessage(val message: String) : SideEffect
    }
}
