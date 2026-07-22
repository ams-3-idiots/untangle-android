package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.navigation.ArchiveRoute
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * "할 일"(홈) MVI ViewModel (TEA-295). Inherits the project's own [BaseViewModel] (core:common)
 * — no external MVI library.
 *
 * On init it subscribes to the home aggregate (Room = SSOT) and reduces each emission into the
 * active/done lists of [TodoContract.State], which the screen renders as one **flat** card list
 * (#133 — the #99 importance sections are gone). Writes that carry a feature rule (add / update /
 * toggle) go through use cases, thin ones (archive / restore / delete / subtask rename) call
 * [TodoRepository] directly (#108); either way the result surfaces back via that same Flow
 * (offline-first, unidirectional). The one write that is **not** immediate is completing a card
 * ([onToggleDone], #147): it is held for [COMPLETION_HOLD_MS] so the check is visible before the
 * Room emission moves the card down. Archiving additionally emits an undoable notice
 * ([TodoContract.SideEffect.ShowUndoMessage] carrying [TodoContract.Intent.RestoreTodo], #138). Todo is
 * **offline-only** — Room is the single source of truth, there is no remote sync (#92). Navigation
 * to the AI chat is a one-shot [TodoContract.SideEffect.Navigate] carrying a neutral
 * core:navigation [ChatRoute]; the app router turns that into the overlay sheet.
 *
 * 그 챗은 사용자가 FAB을 누르지 않아도 열릴 수 있다 (#148): 오늘 할 일이 0개면
 * [TodoContract.Intent.ConsiderAutoOpenChat]을 받아 **프로세스당 1회**([ChatAutoOpenGate]) 같은
 * `Navigate(ChatRoute())`를 방출한다. "지금 띄워도 되는 상황인가"는 호스트가([com.untangle.feature.todo.TodoRoute]
 * 의 `autoOpenChatEnabled`) 알려주고, 나머지 판정은 여기서 한다.
 */
@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeHomeTodos: ObserveHomeTodosUseCase,
    private val addTodo: AddTodoUseCase,
    private val addSubtask: AddSubtaskUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val updateTodo: UpdateTodoUseCase,
    // Archive/delete are one-liner status/soft-delete flips with no feature rule of their own, so
    // (#108) the ViewModel calls the repository directly instead of via dedicated use cases.
    private val repository: TodoRepository,
    // 오늘 0개일 때의 챗 자동 오픈을 프로세스당 1회로 묶는 @Singleton 가드 (#148).
    private val chatAutoOpenGate: ChatAutoOpenGate,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(TodoContract.State()) {

    /**
     * In-flight deferred completions, keyed by todo id (#147) — see [onToggleDone]. Plain map: every
     * access happens on the main dispatcher (intents arrive from the UI, the jobs' bodies resume on
     * `viewModelScope`'s main dispatcher). Entries remove themselves after committing; a second tap
     * cancels one.
     */
    private val completionJobs = mutableMapOf<String, Job>()

    init {
        observeHomeTodos()
            .onEach { home -> dispatch(TodoContract.Event.HomeLoaded(home)) }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            is TodoContract.Intent.ToggleDone ->
                onToggleDone(intent.todo)

            is TodoContract.Intent.EditTodo ->
                dispatch(TodoContract.Event.EditOpened(intent.id))

            TodoContract.Intent.OpenAddSheet ->
                dispatch(TodoContract.Event.AddSheetOpened)

            TodoContract.Intent.CloseAddSheet ->
                dispatch(TodoContract.Event.AddSheetClosed)

            is TodoContract.Intent.SubmitNewTodo -> {
                dispatch(TodoContract.Event.AddSheetClosed)
                viewModelScope.launch {
                    addTodo(intent.title, intent.estimatedMinutes, intent.memo)
                }
            }

            TodoContract.Intent.OpenMenu ->
                dispatch(TodoContract.Event.MenuOpened)

            TodoContract.Intent.CloseMenu ->
                dispatch(TodoContract.Event.MenuClosed)

            TodoContract.Intent.OpenArchive -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(ArchiveRoute))
            }

            TodoContract.Intent.OpenSettings -> {
                // Close the hamburger menu, then navigate to the settings back-stack destination
                // (#91). Carries the neutral core:navigation [SettingsRoute] NavKey — the app router
                // pushes it on top of home (feature:todo never references feature:settings).
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(SettingsRoute))
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))

            TodoContract.Intent.ConsiderAutoOpenChat -> {
                // 오늘 할 일이 하나도 없으면 앱이 알아서 챗을 띄워 오늘 할 일을 정하게 한다 (#148).
                // 세 조건이 모두 맞아야 한다: ① 첫 Room 방출이 끝났고(로딩 중의 빈 목록은 "0개"가
                // 아니라 "아직 모른다") ② 오늘이 실제로 비었고 ③ 이 프로세스에서 아직 안 띄웠다.
                // 게이트 소비를 **마지막**에 두는 것이 계약 — 앞 조건이 하나라도 어긋나면 소비하지
                // 않아야 나중에 조건이 맞을 때 띄울 수 있다.
                //
                // ChatRoute()는 **인자 없이** 연다: 어떤 플로우로 시작할지는 챗이 스스로 판정한다
                // (todo는 챗의 모드를 모른다 — feature ↛ feature).
                val state = currentState
                if (!state.isLoading && state.isEmpty && chatAutoOpenGate.tryConsume()) {
                    setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))
                }
            }

            is TodoContract.Intent.ToggleExpand ->
                dispatch(TodoContract.Event.ExpandToggled(intent.id))

            is TodoContract.Intent.ToggleSubtask ->
                onToggleSubtask(intent.subtask)

            TodoContract.Intent.CloseEdit ->
                dispatch(TodoContract.Event.EditClosed)

            is TodoContract.Intent.UpdateDetails ->
                viewModelScope.launch {
                    updateTodo(intent.id, intent.title, intent.memo, intent.estimatedMinutes)
                }

            is TodoContract.Intent.UpdateSubtaskTitle -> {
                // A one-column write with no feature rule beyond "빈 제목은 저장하지 않는다", so the
                // ViewModel talks to the repository directly (#108, same as archive/restore/delete)
                // instead of growing a pass-through use case.
                val title = intent.title.trim()
                if (title.isNotEmpty()) {
                    viewModelScope.launch { repository.updateTitle(intent.id, title) }
                }
            }

            is TodoContract.Intent.DeleteSubtask ->
                // Soft delete, no confirmation (#138) — the row is a single check-off step.
                viewModelScope.launch { repository.delete(intent.id) }

            is TodoContract.Intent.RestoreTodo ->
                // 보관 실행취소 (#138): the snackbar action fires this back through the Route.
                viewModelScope.launch { repository.setStatus(intent.id, TaskStatus.ACTIVE) }

            is TodoContract.Intent.AddSubtask ->
                currentState.editTargetId?.let { parentId ->
                    viewModelScope.launch { addSubtask(parentId, intent.title) }
                } ?: Unit

            TodoContract.Intent.SplitTodo -> {
                // Open the Chat overlay in 쪼개기 with this todo as context (§5 (b), picker skipped):
                // close the edit sheet first (an open ModalBottomSheet is a separate window that
                // would sit over the overlay), then navigate carrying the target id as ChatRoute
                // itemId (the UUID string as-is, #95 — no conversion). Chat looks the id up to
                // mount the context card and files subtasks under it.
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = it))) }
            }

            TodoContract.Intent.ArchiveFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let {
                    viewModelScope.launch { repository.setStatus(it, TaskStatus.ARCHIVED) }
                    // 보관은 되돌릴 수 있어야 한다 (#138): the notice carries its own reverse
                    // operation, which the Route fires back if the user taps "실행취소".
                    setSideEffect(
                        TodoContract.SideEffect.ShowUndoMessage(
                            message = "보관함으로 옮겼어요",
                            undo = TodoContract.Intent.RestoreTodo(it),
                        ),
                    )
                }
            }

            TodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { repository.delete(it) } }
            }
        }
    }

    /**
     * Card check tapped (#147) — completing an active card is [deferred][deferCompletion],
     * un-checking a done one commits immediately.
     */
    private fun onToggleDone(todo: Todo) {
        if (todo.status != TaskStatus.ACTIVE) {
            viewModelScope.launch { toggleTodo(todo) }
            return
        }
        deferCompletion(todo.id) { toggleTodo(todo) }
    }

    /**
     * Subtask check tapped — the same deal as [onToggleDone] (#147). A subtask needs it just as
     * much: home lists **미완료 rows only**, so committing straight away made the row vanish under
     * the finger, and in the detail sheet it jumped to the 완료 partition just as instantly.
     */
    private fun onToggleSubtask(subtask: Subtask) {
        if (subtask.isDone) {
            viewModelScope.launch { toggleTodo(subtask.id, currentlyDone = true) }
            return
        }
        deferCompletion(subtask.id) { toggleTodo(subtask.id, currentlyDone = false) }
    }

    /**
     * Hold a completion on screen before writing it (#147) — the shared mechanism behind both the
     * card check and the subtask check.
     *
     * Committing straight away is invisible: the write lands, the SSOT Flow re-emits, and the same
     * frame both ticks the check and moves (or removes) the row. Instead we mark [id] in
     * [TodoContract.State.completingIds] — the row renders as done *in place* — hold for
     * [COMPLETION_HOLD_MS], and only then run [commit]. The Room emission is what finally moves the
     * row, animated by `animateItem`.
     *
     * A second tap inside the window **cancels**: nothing was ever written, so there is nothing to
     * roll back (and a process death inside the window is the same story — the row stays active).
     */
    private fun deferCompletion(id: String, commit: suspend () -> Unit) {
        completionJobs.remove(id)?.let { pending ->
            pending.cancel()
            dispatch(TodoContract.Event.CompletionCancelled(id))
            return
        }

        dispatch(TodoContract.Event.CompletionStarted(id))
        completionJobs[id] = viewModelScope.launch {
            delay(COMPLETION_HOLD_MS)
            // The commit itself clears the mark: the next HomeLoaded no longer reports this id as
            // pending, and reduce prunes it (see [TodoContract.Event.CompletionStarted]).
            commit()
            completionJobs -= id
        }
    }

    override fun reduce(state: TodoContract.State, event: TodoContract.Event): TodoContract.State =
        when (event) {
            is TodoContract.Event.HomeLoaded -> state.copy(
                active = event.home.active,
                done = event.home.done,
                isLoading = false,
                // A pending completion is "settled" the moment its row stops being incomplete —
                // that emission *is* the commit (#147). Intersecting also drops ids whose row
                // vanished (deleted/archived from the sheet) so the set can never leak.
                completingIds = state.completingIds.intersect(event.home.incompleteIds()),
            )

            is TodoContract.Event.CompletionStarted ->
                state.copy(completingIds = state.completingIds + event.id)

            is TodoContract.Event.CompletionCancelled ->
                state.copy(completingIds = state.completingIds - event.id)

            TodoContract.Event.AddSheetOpened -> state.copy(isAddSheetOpen = true)
            TodoContract.Event.AddSheetClosed -> state.copy(isAddSheetOpen = false)

            TodoContract.Event.MenuOpened -> state.copy(isMenuOpen = true)
            TodoContract.Event.MenuClosed -> state.copy(isMenuOpen = false)

            // #133: the set records the **collapsed** cards (default = every card expanded), so the
            // toggle logic is unchanged — only the field's meaning is inverted.
            is TodoContract.Event.ExpandToggled -> state.copy(
                collapsedIds = if (event.id in state.collapsedIds) {
                    state.collapsedIds - event.id
                } else {
                    state.collapsedIds + event.id
                },
            )

            is TodoContract.Event.EditOpened -> state.copy(editTargetId = event.id)
            TodoContract.Event.EditClosed -> state.copy(editTargetId = null)
        }

    /**
     * Every id in this aggregate that is **still not done** — active parents plus the unchecked
     * subtasks under any parent. A pending completion (#147) survives exactly as long as its id is
     * in here; the emission that drops it out *is* the commit that moves the row.
     */
    private fun TodoHome.incompleteIds(): Set<String> = buildSet {
        active.forEach { add(it.id) }
        // Children of done parents count too: the detail sheet can stay open on a parent that was
        // just completed, and its subtasks remain checkable there.
        (active + done).forEach { parent ->
            parent.subtasks.forEach { if (!it.isDone) add(it.id) }
        }
    }

    internal companion object {
        /**
         * How long a completion is held on screen before it is written (#147). Measured off the
         * reference recording the user supplied (체크 채움 ~0.2s + 유지 ~0.3s before the row leaves),
         * rounded to 450ms: long enough to read as "완료됐다", short enough that the card reaching
         * the completed run never feels delayed.
         */
        const val COMPLETION_HOLD_MS = 450L
    }
}
