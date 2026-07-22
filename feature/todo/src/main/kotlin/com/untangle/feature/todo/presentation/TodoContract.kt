package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

/**
 * 하루에 배정할 수 있는 **최상위 할 일 수 상한** (#148) — "오늘 할 일 3개"는 제품 전역 규칙이라
 * 화면마다 숫자를 흩뿌리지 않고 이름 붙인 이 상수 하나로만 센다.
 *
 * 상한에 닿으면 홈 헤더의 [+]는 **비활성이 아니라 사라진다**(사용자 결정) — 누를 수 있는데 거절
 * 당하는 것보다, 오늘 몫이 다 찼다는 사실이 화면에 그대로 드러나는 편이 낫다.
 */
internal const val MAX_TODAY_TODOS = 3

/**
 * MVI contract for the "오늘 할 일"(홈) screen — State, Intent and one-shot SideEffect unified in a
 * single file. Stays `internal` (vertical slice); only [com.untangle.feature.todo.TodoRoute] is
 * public.
 *
 * #133 flat 리스트: the #99 importance sections (지금/이어서/나중에 할 일) and the trailing 완료
 * section are gone — the design mock renders **one flat card list** (active first, then completed)
 * under a 타이틀 → 날짜줄 → 진행률 칸 header. There is no section header, so no per-section
 * expand state either.
 *
 * #138 우선순위 UI 은퇴: neither sheet lets the user pick an importance any more, so no intent
 * carries one (the column and the stored value stay — see
 * [com.untangle.feature.todo.domain.repository.TodoRepository.add]). The 상세 시트 grew two subtask
 * seams instead ([Intent.UpdateSubtaskTitle] / [Intent.DeleteSubtask]) and archiving is undoable
 * ([SideEffect.ShowUndoMessage] → [Intent.RestoreTodo]).
 */
internal interface TodoContract {

    /**
     * Immutable snapshot the home screen renders from.
     *
     * @param active active parents, already importance high→low (the DAO's `CASE` ordering — the
     *   flat list preserves it verbatim, see [items]).
     * @param done completed parents, appended after [active] in [items].
     * @param isLoading true until the first Room emission arrives.
     * @param isAddSheetOpen whether the manual-add ("할 일 입력") sheet is shown.
     * @param isMenuOpen whether the header hamburger (≡) menu {보관함, 설정} is shown.
     * @param collapsedIds ids of the cards whose inline subtask list is **collapsed**. Inverted in
     *   #133 (was `expandedIds`): the design opens every card's subtask list by default (`c1open`),
     *   so the empty default set = 전부 펼침 and the chevron only records deviations from it.
     *   Presentation-only, never persisted.
     * @param editTargetId id of the todo whose edit sheet (§4-B follow-up ③) is open, or `null`.
     *   An **id**, not a [Todo] snapshot — the sheet resolves [editTarget] from the live sections
     *   on every Room re-emission, so subtask adds/toggles refresh while the sheet stays open.
     * @param completingIds ids of the cards the user just checked whose completion has **not been
     *   committed to Room yet** (#147). While an id sits here the card stays in [active] but renders
     *   as done (filled check, strikethrough) *in place*, which is the whole point: the write is
     *   deferred by [TodoViewModel.COMPLETION_HOLD_MS] so the completion is observable before the
     *   card slides down to the completed run. Presentation-only, never persisted — a process death
     *   inside the window simply leaves the todo active (nothing was written).
     */
    data class State(
        val active: List<Todo> = emptyList(),
        val done: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
        val isAddSheetOpen: Boolean = false,
        val isMenuOpen: Boolean = false,
        val collapsedIds: Set<String> = emptySet(),
        val editTargetId: String? = null,
        val completingIds: Set<String> = emptySet(),
    ) : BaseContract.State {

        /**
         * The flat home list (#133): [active] — already sorted importance high→low by the DAO
         * `CASE`, order preserved — followed by [done]. Archived tasks are not on home (보관함 page).
         */
        val items: List<Todo> get() = active + done

        /** Completed count — the number of filled 진행률 칸 in the header. */
        val completedCount: Int get() = done.size

        /** Total count — one 진행률 칸 per home item (#133 D6, no cap). */
        val totalCount: Int get() = items.size

        /**
         * 오늘 배정분이 상한([MAX_TODAY_TODOS])에 찼는지 (#148) — 헤더 [+]를 감추는 **유일한**
         * 판정 지점. [totalCount]가 이미 "오늘 배정된 active + done"이라(#141 날짜 필터) 상한을
         * 위해 새 상태나 쿼리를 더할 필요가 없다.
         */
        val isAtDailyCap: Boolean get() = totalCount >= MAX_TODAY_TODOS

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

        /**
         * Card check-circle tapped — flips ACTIVE↔DONE (persisted).
         *
         * Completing an active todo is **deferred** (#147): the ViewModel marks it
         * [State.completingIds] first and only writes after the hold window, so the check fills in
         * place before the card moves. Tapping again inside that window cancels the completion
         * outright. Un-checking a done todo commits immediately (undoing should not make the user
         * wait).
         */
        data class ToggleDone(val todo: Todo) : Intent

        /** 활성 카드 탭 — 상세/편집 시트 직행(#116 C-1). */
        data class EditTodo(val id: String) : Intent

        /** Open the manual-add ("할 일 입력") sheet (header +). */
        data object OpenAddSheet : Intent

        /** Dismiss the manual-add sheet. */
        data object CloseAddSheet : Intent

        /**
         * Submit the manual-add sheet (send button / IME) — inserts immediately (§2, AI-free)
         * with the sheet's picked [estimatedMinutes] and optional [memo], then closes the sheet
         * (§4-C ③). No importance: 우선순위 UI가 은퇴해(#138) 사용자가 고를 경로가 없다 — the stored
         * value is fixed by the repository.
         */
        data class SubmitNewTodo(
            val title: String,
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

        /**
         * 자동 오픈 후보 상황이 갱신됐다 (#148) — 호스트가 "지금은 챗을 자동으로 띄워도 되는
         * 상황"이라고 알릴 때, 그리고 그 뒤 홈 상태가 바뀔 때마다 들어온다.
         *
         * **여는 조건 판정과 프로세스당 1회 가드는 전부 [TodoViewModel]에 있다** — 호스트는 허용
         * 신호만 주고(온보딩 챗·회고가 덮고 있으면 주지 않는다), 첫 Room 방출이 끝났는지·오늘이
         * 비었는지·이미 띄웠는지는 ViewModel이 본다(UI 없이 테스트 가능하도록).
         */
        data object ConsiderAutoOpenChat : Intent

        /**
         * Card title-row chevron tapped — expand/collapse the inline subtask list. Name kept from
         * §4-B ②; the state it drives is now the inverted [State.collapsedIds] (#133).
         */
        data class ToggleExpand(val id: String) : Intent

        /** Subtask check tapped (inline expand or edit sheet) — flips ACTIVE↔DONE (persisted). */
        data class ToggleSubtask(val subtask: Subtask) : Intent

        /** Dismiss the edit sheet (X / scrim) — edits are already persisted, nothing to save. */
        data object CloseEdit : Intent

        /**
         * An edit-sheet field changed — persist immediately (즉시 반영, §4-B ③). Carries the
         * sheet's full current draft (all three editable fields — 우선순위는 #138에서 은퇴) so the
         * partial update never regresses a sibling field.
         */
        data class UpdateDetails(
            val id: String,
            val title: String,
            val memo: String?,
            val estimatedMinutes: Int?,
        ) : Intent

        /** Edit sheet [+ 하위 작업 추가] submitted — inserts a subtask under the edit target. */
        data class AddSubtask(val title: String) : Intent

        /**
         * 상세 시트 하위 행의 인라인 제목 편집 커밋 (#138) — the row's own title only. A narrow
         * write: memo / estimate / status / parentId of the subtask row are untouched (a subtask is
         * a check-off step, it has no other editable field). A blank title is ignored by the
         * ViewModel (the row keeps its last real name).
         */
        data class UpdateSubtaskTitle(val id: String, val title: String) : Intent

        /**
         * 하위 행 ⋯ 메뉴 "삭제" (#138) — soft-deletes that single subtask **without a confirmation
         * dialog** (하위작업은 되돌리기 비용이 낮은 한 줄짜리 단계라 확인 게이트를 두지 않는다;
         * 부모 삭제는 여전히 시트가 확인 다이얼로그를 띄운다).
         */
        data class DeleteSubtask(val id: String) : Intent

        /**
         * 보관 실행취소 (#138) — puts an archived todo back to [com.untangle.core.common.model.TaskStatus.ACTIVE].
         * Not surfaced by any button: it travels inside [SideEffect.ShowUndoMessage] and is fired
         * back by [com.untangle.feature.todo.TodoRoute] when the snackbar's "실행취소" is tapped.
         */
        data class RestoreTodo(val id: String) : Intent

        /** Edit sheet [할 일 쪼개기] — open the Chat 쪼개기 overlay with this todo as context (§5 (b), picker skipped). */
        data object SplitTodo : Intent

        /**
         * Edit sheet ⋯ menu "나중으로" — archive the edit target and close the sheet. Emits an
         * undoable notice ([SideEffect.ShowUndoMessage] carrying [RestoreTodo]) so a mis-tap is one
         * tap away from being reverted (#138).
         */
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

        /** The manual-add ("할 일 입력") sheet opened. */
        data object AddSheetOpened : Event

        /** The manual-add sheet closed (dismiss / submit). */
        data object AddSheetClosed : Event

        /** The header hamburger (≡) menu opened. */
        data object MenuOpened : Event

        /** The header hamburger menu closed (dismiss / archive / settings). */
        data object MenuClosed : Event

        /** A card's inline subtask list expand/collapse flipped — toggles [State.collapsedIds] (#133). */
        data class ExpandToggled(val id: String) : Event

        /**
         * A card's completion animation started (#147) — the card is checked on screen but the
         * Room write is still pending. There is deliberately **no** "completion committed" event:
         * the commit is observed through [HomeLoaded] (the id leaves `home.active`), which keeps
         * the checked look on screen right up to the emission that moves the card — a separate
         * settle event would drop the mark one frame early and flash the card back to unchecked.
         */
        data class CompletionStarted(val id: String) : Event

        /** A pending completion was cancelled by a second tap inside the hold window (#147). */
        data class CompletionCancelled(val id: String) : Event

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
         * seam for "준비 중" style placeholders. No action button (the Route passes `null`).
         */
        data class ShowMessage(val message: String) : SideEffect

        /**
         * An **undoable** one-shot notice (#138). [com.untangle.feature.todo.TodoRoute] shows
         * [message] on the app-owned snackbar host with a "실행취소" action label and, if the user
         * taps it (`onShowSnackbar` returns `true`), fires [undo] straight back into
         * [TodoViewModel.handleIntent]. That is the whole contract: the effect carries the reverse
         * operation as data, so the Route stays a dumb wire and the "무엇을 되돌리는가" decision
         * lives in the ViewModel that emitted it (e.g. 보관 → [Intent.RestoreTodo]).
         */
        data class ShowUndoMessage(val message: String, val undo: Intent) : SideEffect
    }
}
