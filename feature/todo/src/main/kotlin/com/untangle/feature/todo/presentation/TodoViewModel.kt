package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ArchiveRoute
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddSubtaskUseCase
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.domain.usecase.UpdateTodoUseCase
import com.untangle.feature.todo.logTaskDetailViewed
import com.untangle.feature.todo.logTaskStatusChanged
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
    private val analytics: AnalyticsHelper,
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

            is TodoContract.Intent.EditTodo -> {
                dispatch(TodoContract.Event.EditOpened(intent.id))
                analytics.logTaskDetailViewed(
                    taskId = intent.id,
                    isSplit = currentState.items.firstOrNull { it.id == intent.id }
                        ?.subtasks?.isNotEmpty(),
                )
            }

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

            is TodoContract.Intent.RestoreTodo -> {
                // 방금 보관한 행이라 홈 스냅샷 밖 — from만 확실하고 크기·하위 수는 모른다(모름은
                // 0이 아니라 미기재로 나간다).
                logStatusChanged(intent.id, from = TaskStatus.ARCHIVED, to = TaskStatus.ACTIVE)
                // 상태만 되돌리면 배정일이 지난 날짜에 묶여 홈(오늘 정확 일치)에도 보관함(더 이상
                // archived 아님)에도 없는 미아가 된다 — 스낵바가 새벽 4시 경계를 걸치면 실제로 갈린다.
                viewModelScope.launch { repository.restore(intent.id) }
            }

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
                    // 시트는 활성 카드에서만 열리지만 안에서 체크될 수 있다 — 스냅샷에 있으면 그 값이 이긴다.
                    logStatusChanged(it, from = TaskStatus.ACTIVE, to = TaskStatus.ARCHIVED)
                    viewModelScope.launch { repository.setStatus(it, TaskStatus.ARCHIVED) }
                    setSideEffect(
                        TodoContract.SideEffect.ShowUndoMessage(
                            message = uiText(R.string.todo_snackbar_archived),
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
            logStatusChanged(todo.id, from = todo.status, to = TaskStatus.ACTIVE)
            viewModelScope.launch { toggleTodo(todo) }
            return
        }
        deferCompletion(todo.id) {
            logStatusChanged(todo.id, from = TaskStatus.ACTIVE, to = TaskStatus.DONE)
            toggleTodo(todo)
        }
    }

    /**
     * 하위 체크도 지연 커밋 — 홈은 미완료 행만 나열해 즉시 커밋하면 행이 손가락 아래에서 사라지고,
     * 상세 시트도 완료 파티션으로 즉시 점프한다.
     */
    private fun onToggleSubtask(subtask: Subtask) {
        if (subtask.isDone) {
            logStatusChanged(subtask.id, from = TaskStatus.DONE, to = TaskStatus.ACTIVE)
            viewModelScope.launch { toggleTodo(subtask.id, currentlyDone = true) }
            return
        }
        deferCompletion(subtask.id) {
            logStatusChanged(subtask.id, from = TaskStatus.ACTIVE, to = TaskStatus.DONE)
            toggleTodo(subtask.id, currentlyDone = false)
        }
    }

    /**
     * 상태 전이 1건 — **쓰기 직전에만** 부른다. 두 성질이 거기서 나온다: (a) 유예 창에서 취소된 완료는
     * 이 지점에 도달하지 못해 이벤트를 남기지 않고, (b) 스냅샷이 아직 전이 전 값이라 크기·하위 수가
     * 사후값으로 흔들리지 않는다(쓰기가 끝나면 SSOT 재방출이 이미 행을 옮긴다).
     *
     * 조회는 없다 — 필요한 사실은 전부 [TodoHome]으로 이미 메모리에 있다(체크 토글은 빈번한 동작이라
     * 전이마다 DB를 한 번 더 읽을 이유가 없다).
     *
     * @param from 스냅샷에 없는 행(보관 등)일 때만 쓰이는 폴백 — 목록에 있으면 그 행의 실제 상태가 이긴다.
     */
    private fun logStatusChanged(id: String, from: TaskStatus, to: TaskStatus) {
        val items = currentState.items
        val parent = items.firstOrNull { it.id == id }
        val step = if (parent == null) {
            items.firstNotNullOfOrNull { p -> p.subtasks.firstOrNull { it.id == id } }
        } else {
            null
        }
        val stepStatus = step?.let { if (it.isDone) TaskStatus.DONE else TaskStatus.ACTIVE }

        analytics.logTaskStatusChanged(
            taskId = id,
            parentId = step?.parentId,
            from = parent?.status ?: stepStatus ?: from,
            to = to,
            sizeAtCreation = parent?.estimatedMinutes ?: step?.estimatedMinutes,
            // 하위 행의 자식 수는 0이고 부모의 수를 빌려 오지 않는다 — 둘 다 못 찾으면 null(모름).
            subtaskCount = parent?.subtasks?.size ?: step?.let { 0 },
            completedSubtasks = parent?.subtasks?.count { it.isDone } ?: step?.let { 0 },
        )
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
                // 시트 열림 플래그도 같은 방출로 프룬한다. 파생 [TodoContract.State.editTarget]은 대상이
                // 목록에 없으면 null이라, id만 남으면 화면에 없는 시트가 "열린 채"로 래치돼 홈이 다시
                // 컴포즈될 때(다른 목적지에서 뒤로가기) 되살아난다. 시트를 여는 경로는 **목록에 있는
                // 카드 탭**뿐이라 이 프룬이 방금 연 시트를 닫을 수는 없다.
                editTargetId = state.editTargetId?.takeIf { event.home.hasTask(it) },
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

    /**
     * 편집 시트가 대상을 찾는 술어 — [TodoContract.State.editTarget] 파생과 **같은 범위**(활성 ∪ 완료)여야
     * 플래그와 화면이 어긋나지 않는다. 하위 행은 시트 대상이 아니라 세지 않는다.
     */
    private fun TodoHome.hasTask(id: String): Boolean =
        active.any { it.id == id } || done.any { it.id == id }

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
