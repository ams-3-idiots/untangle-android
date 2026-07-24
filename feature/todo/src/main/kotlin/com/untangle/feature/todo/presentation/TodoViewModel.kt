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

@HiltViewModel
internal class TodoViewModel @Inject constructor(
    observeHomeTodos: ObserveHomeTodosUseCase,
    private val addTodo: AddTodoUseCase,
    private val addSubtask: AddSubtaskUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val updateTodo: UpdateTodoUseCase,
    private val repository: TodoRepository,
    private val chatAutoOpenGate: ChatAutoOpenGate,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(TodoContract.State()) {

    /** 진행 중 지연 커밋 Job(id 키) — plain map: 모든 접근이 메인 디스패처(인텐트 처리 + viewModelScope 재개). */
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
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(SettingsRoute))
            }

            TodoContract.Intent.OpenChatFab ->
                setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute()))

            TodoContract.Intent.ConsiderAutoOpenChat -> {
                // 로딩 중의 빈 목록은 "0개"가 아니라 "아직 모른다". 게이트 소비는 마지막 — 앞 조건이
                // 어긋난 채 소비하면 정작 띄워야 할 때 못 띄운다. ChatRoute()는 인자 없이 연다
                // (플로우 판정은 챗 몫 — feature ↛ feature).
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
                val title = intent.title.trim()
                if (title.isNotEmpty()) {
                    viewModelScope.launch { repository.updateTitle(intent.id, title) }
                }
            }

            is TodoContract.Intent.DeleteSubtask ->
                viewModelScope.launch { repository.delete(intent.id) }

            is TodoContract.Intent.RestoreTodo ->
                viewModelScope.launch { repository.setStatus(intent.id, TaskStatus.ACTIVE) }

            is TodoContract.Intent.AddSubtask ->
                currentState.editTargetId?.let { parentId ->
                    viewModelScope.launch { addSubtask(parentId, intent.title) }
                } ?: Unit

            TodoContract.Intent.SplitTodo -> {
                // 편집 시트를 먼저 닫는다 — 열린 ModalBottomSheet은 자체 window라 챗 오버레이 위를 덮는다.
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let { setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = it))) }
            }

            TodoContract.Intent.ArchiveFromEdit -> {
                val id = currentState.editTargetId
                dispatch(TodoContract.Event.EditClosed)
                id?.let {
                    viewModelScope.launch { repository.setStatus(it, TaskStatus.ARCHIVED) }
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

    private fun onToggleDone(todo: Todo) {
        if (todo.status != TaskStatus.ACTIVE) {
            viewModelScope.launch { toggleTodo(todo) }
            return
        }
        deferCompletion(todo.id) { toggleTodo(todo) }
    }

    /**
     * 하위 체크도 지연 커밋 — 홈은 미완료 행만 나열해 즉시 커밋하면 행이 손가락 아래에서 사라지고,
     * 상세 시트도 완료 파티션으로 즉시 점프한다.
     */
    private fun onToggleSubtask(subtask: Subtask) {
        if (subtask.isDone) {
            viewModelScope.launch { toggleTodo(subtask.id, currentlyDone = true) }
            return
        }
        deferCompletion(subtask.id) { toggleTodo(subtask.id, currentlyDone = false) }
    }

    /**
     * 완료를 화면에 잡아둔 뒤 쓰는 공용 지연 커밋 — 즉시 쓰면 SSOT 재방출이 같은 프레임에 체크와
     * 행 이동을 겹쳐 완료가 보이지 않는다. 창 안 재탭 = 취소(쓴 것이 없어 롤백 불필요).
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
            // 마크 해제는 커밋이 부른 다음 HomeLoaded의 프룬이 한다([TodoContract.Event.CompletionStarted]).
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
                // 커밋 관찰 = 이 교집합 프룬(그 방출이 곧 커밋). 사라진 행(삭제/보관)의 id도 함께 떨어져 세트가 새지 않는다.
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

    /** 아직 미완료인 모든 id(활성 부모 ∪ 미체크 하위) — 지연 커밋 마크는 id가 여기 있는 동안만 산다. */
    private fun TodoHome.incompleteIds(): Set<String> = buildSet {
        active.forEach { add(it.id) }
        // 완료된 부모의 하위도 센다: 상세 시트가 방금 완료된 부모에 열린 채 하위를 체크할 수 있다.
        (active + done).forEach { parent ->
            parent.subtasks.forEach { if (!it.isDone) add(it.id) }
        }
    }

    internal companion object {
        /**
         * 완료를 화면에 잡아두는 유예 — 레퍼런스 녹화 실측(체크 채움 ~0.2s + 유지 ~0.3s)을 450ms로
         * 반올림: "완료됐다"로 읽히기엔 충분히 길고, 지연으로 느껴지지 않을 만큼 짧다.
         */
        const val COMPLETION_HOLD_MS = 450L
    }
}
