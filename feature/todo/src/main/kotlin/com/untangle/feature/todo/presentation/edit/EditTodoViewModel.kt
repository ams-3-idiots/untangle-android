package com.untangle.feature.todo.presentation.edit

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.time.atLogicalToday
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.TimerRoute
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.logReminderChanged
import com.untangle.feature.todo.logTaskCreated
import com.untangle.feature.todo.logTaskDetailViewed
import com.untangle.feature.todo.logTaskEdited
import com.untangle.feature.todo.logTaskStatusChanged
import com.untangle.feature.todo.logTodoEditOpened
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
internal class EditTodoViewModel @Inject constructor(
    private val saveTodoEditUseCase: SaveTodoEditUseCase,
    private val todoRepository: TodoRepository,
    private val analyticsHelper: AnalyticsHelper,
) : BaseViewModel<EditTodoContract.State, EditTodoContract.Intent, EditTodoContract.Event, EditTodoContract.SideEffect>(
    EditTodoContract.State(),
) {

    private var openJob: Job? = null

    override fun handleIntent(intent: EditTodoContract.Intent) {
        when (intent) {
            is EditTodoContract.Intent.Open -> {
                openJob?.cancel()
                // 회전·탭 복귀로 호스트가 다시 컴포지션에 들어와도 같은 id의 Open이 온다 — 다시 읽으면 편집 중인 초안을 저장된 값으로 덮는다.
                if (currentState.edit?.origin?.id == intent.id) return
                openJob = viewModelScope.launch { open(intent.id) }
            }

            EditTodoContract.Intent.Close -> {
                openJob?.cancel()
                dispatch(EditTodoContract.Event.Closed)
            }

            is EditTodoContract.Intent.DraftTitleChanged ->
                updateDraft { it.copy(title = intent.title) }

            is EditTodoContract.Intent.DraftMemoChanged ->
                updateDraft { it.copy(memo = intent.memo.ifEmpty { null }) }

            is EditTodoContract.Intent.DraftMinutesChanged ->
                updateDraft { it.copy(estimatedMinutes = intent.minutes) }

            is EditTodoContract.Intent.DraftReminderChanged ->
                updateDraft { draft ->
                    draft.copy(remindAt = intent.at?.let { t -> draft.plannedFor?.atWallClock(t) ?: t.atLogicalToday() })
                }

            EditTodoContract.Intent.DraftToggleDone ->
                updateDraft {
                    it.copy(status = if (it.status == TaskStatus.DONE) TaskStatus.ACTIVE else TaskStatus.DONE)
                }

            is EditTodoContract.Intent.DraftAddSubtask -> {
                val title = intent.title.trim()
                if (title.isNotEmpty()) {
                    updateDraft { draft ->
                        // id는 저장 전까지 목록 키로만 쓰는 임시 값이다 — 저장할 때 Repository가 새 id를 발급한다.
                        val row = Subtask(
                            id = UUID.randomUUID().toString(),
                            title = title,
                            isDone = false,
                            parentId = draft.id,
                            estimatedMinutes = null,
                        )
                        draft.copy(subtasks = draft.subtasks + row)
                    }
                }
            }

            is EditTodoContract.Intent.DraftUpdateSubtaskTitle ->
                updateDraft { draft ->
                    draft.mapSubtask(intent.id) { it.copy(title = intent.title) }
                }

            is EditTodoContract.Intent.DraftToggleSubtask ->
                updateDraft { draft ->
                    draft.mapSubtask(intent.id) { it.copy(isDone = !it.isDone) }
                }

            is EditTodoContract.Intent.DraftDeleteSubtask ->
                updateDraft { draft ->
                    draft.copy(subtasks = draft.subtasks.filterNot { it.id == intent.id })
                }

            EditTodoContract.Intent.SaveEdit ->
                commitEditAndClose()

            EditTodoContract.Intent.RequestCloseEdit ->
                if (currentState.edit?.isDirty == true) {
                    dispatch(EditTodoContract.Event.DiscardPromptOpened)
                } else {
                    closeSheet()
                }

            EditTodoContract.Intent.ConfirmDiscard ->
                closeSheet()

            EditTodoContract.Intent.DismissDiscardPrompt ->
                dispatch(EditTodoContract.Event.DiscardPromptClosed)

            EditTodoContract.Intent.SplitTodo -> {
                // AI가 붙일 하위작업이 초안을 덮지 않도록 먼저 커밋한다.
                // 시트를 닫는 것도 필수 — 열린 ModalBottomSheet은 자체 window라 챗 오버레이 위를 덮는다.
                val source = if (currentState.edit?.draft?.subtasks?.isNotEmpty() == true) {
                    "detail_split_more"
                } else {
                    "detail_split"
                }
                val isSample = currentState.edit?.origin?.isSample == true
                val id = commitEditAndClose()
                id?.let {
                    val route = if (isSample) ChatRoute(splitIntro = true, source = source) else ChatRoute(itemId = it, source = source)
                    setSideEffect(EditTodoContract.SideEffect.Navigate(route))
                }
            }

            EditTodoContract.Intent.StartFocusTimer -> {
                val id = commitEditAndClose()
                id?.let { setSideEffect(EditTodoContract.SideEffect.Navigate(TimerRoute(taskId = it))) }
            }

            EditTodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.edit?.origin?.id
                closeSheet()
                id?.let { viewModelScope.launch { withContext(NonCancellable) { todoRepository.delete(it) } } }
            }
        }
    }

    private suspend fun readEditable(id: String): Todo? =
        todoRepository.getTodo(id)?.takeIf { it.status != TaskStatus.ARCHIVED }

    private suspend fun open(id: String) {
        val todo = readEditable(id)
        if (todo == null) {
            setSideEffect(EditTodoContract.SideEffect.Dismissed)
            return
        }
        dispatch(EditTodoContract.Event.Opened(todo))
        val isSplit = todo.subtasks.isNotEmpty()
        analyticsHelper.logTaskDetailViewed(taskId = todo.id, isSample = todo.isSample, isSplit = isSplit)
        analyticsHelper.logTodoEditOpened(todo.id, todo.isSample, isSplit)
    }

    private fun closeSheet() {
        dispatch(EditTodoContract.Event.Closed)
        setSideEffect(EditTodoContract.SideEffect.Dismissed)
    }

    private fun updateDraft(transform: (Todo) -> Todo) {
        val draft = currentState.edit?.draft ?: return
        dispatch(EditTodoContract.Event.DraftChanged(transform(draft)))
    }

    private fun Todo.mapSubtask(subtaskId: String, transform: (Subtask) -> Subtask): Todo =
        copy(subtasks = subtasks.map { if (it.id == subtaskId) transform(it) else it })

    private fun commitEditAndClose(): String? {
        val edit = currentState.edit
        closeSheet()
        if (edit != null) {
            viewModelScope.launch {
                // 호스트를 든 엔트리는 탭 전환으로 pop되어 VM이 지워진다 — 순차 쓰기를 NonCancellable로 끝내 반쯤 남기지 않는다.
                val result = withContext(NonCancellable) {
                    readEditable(edit.origin.id)?.let { saveTodoEditUseCase(edit.origin, edit.draft) }
                } ?: return@launch
                val saved = result.todo
                val existingIds = edit.origin.subtasks.mapTo(mutableSetOf()) { it.id }
                saved.subtasks.filter { it.id !in existingIds }.forEach { row ->
                    analyticsHelper.logTaskCreated(
                        taskId = row.id,
                        parentId = saved.id,
                        isSample = edit.origin.isSample,
                        sizeAtCreation = row.estimatedMinutes,
                        titleLength = row.title.length,
                        memoLength = 0,
                    )
                    if (row.isDone) {
                        analyticsHelper.logTaskStatusChanged(
                            taskId = row.id,
                            parentId = saved.id,
                            isSample = edit.origin.isSample,
                            from = TaskStatus.ACTIVE,
                            to = TaskStatus.DONE,
                            sizeAtCreation = row.estimatedMinutes,
                            subtaskCount = 0,
                            completedSubtasks = 0,
                        )
                    }
                }
                logEditTransitions(edit.origin, saved)
                analyticsHelper.logTaskEdited(
                    origin = edit.origin,
                    saved = saved,
                    elapsedMs = edit.openedAt.elapsedNow().inWholeMilliseconds,
                )
                if (result.isReminderRejected) {
                    // 거부는 아무것도 쓰지 않아 저장된 시각이 곧 이전 값이다 — 되돌릴 초안은 시트와 함께 이미 사라졌다.
                    setSideEffect(EditTodoContract.SideEffect.ShowMessage(uiText(R.string.todo_snackbar_reminder_past)))
                } else {
                    analyticsHelper.logReminderChanged(
                        taskId = edit.origin.id,
                        isSample = edit.origin.isSample,
                        before = edit.origin.remindAt,
                        after = saved.remindAt,
                    )
                }
            }
        }
        return edit?.origin?.id
    }

    /** 조건은 [SaveTodoEditUseCase]의 토글 분기와 같아야 한다 — 이벤트가 실제 쓰기와 1:1로 대응한다. */
    private fun logEditTransitions(origin: Todo, draft: Todo) {
        if (draft.status != origin.status) {
            analyticsHelper.logTaskStatusChanged(
                taskId = origin.id,
                parentId = null,
                isSample = origin.isSample,
                from = origin.status,
                to = draft.status,
                sizeAtCreation = origin.estimatedMinutes,
                subtaskCount = origin.subtasks.size,
                completedSubtasks = origin.subtasks.count { it.isDone },
            )
        }

        val saved = origin.subtasks.associateBy { it.id }
        draft.subtasks.forEach { row ->
            val stored = saved[row.id] ?: return@forEach
            if (row.isDone != stored.isDone) {
                analyticsHelper.logTaskStatusChanged(
                    taskId = stored.id,
                    parentId = origin.id,
                    isSample = origin.isSample,
                    from = statusOf(stored.isDone),
                    to = statusOf(row.isDone),
                    sizeAtCreation = stored.estimatedMinutes,
                    subtaskCount = 0,
                    completedSubtasks = 0,
                )
            }
        }
    }

    private fun statusOf(isDone: Boolean) = if (isDone) TaskStatus.DONE else TaskStatus.ACTIVE

    override fun reduce(state: EditTodoContract.State, event: EditTodoContract.Event): EditTodoContract.State =
        when (event) {
            is EditTodoContract.Event.Opened ->
                state.copy(edit = EditSheetUiState(origin = event.todo, draft = event.todo))

            EditTodoContract.Event.Closed -> state.copy(edit = null)

            is EditTodoContract.Event.DraftChanged ->
                state.copy(edit = state.edit?.copy(draft = event.draft))

            EditTodoContract.Event.DiscardPromptOpened ->
                state.copy(edit = state.edit?.copy(isDiscardDialogVisible = true))

            EditTodoContract.Event.DiscardPromptClosed ->
                state.copy(edit = state.edit?.copy(isDiscardDialogVisible = false))
        }
}
