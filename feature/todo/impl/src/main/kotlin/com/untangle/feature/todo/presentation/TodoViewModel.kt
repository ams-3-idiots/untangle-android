package com.untangle.feature.todo.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.ui.uiText
import com.untangle.feature.todo.R
import com.untangle.feature.todo.api.TodoRequest
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.EditingActivityRepository
import com.untangle.feature.todo.domain.repository.ReportRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.ClaimReviewPromptUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.logInboxFeedbackSent
import com.untangle.feature.todo.logReminderChanged
import com.untangle.feature.todo.logTaskCreated
import com.untangle.feature.todo.logTaskDetailViewed
import com.untangle.feature.todo.logTaskEdited
import com.untangle.feature.todo.logTaskListViewed
import com.untangle.feature.todo.logTaskStatusChanged
import com.untangle.feature.todo.logTodoEditOpened
import com.untangle.feature.todo.logTodoEntry
import com.untangle.feature.todo.logNotificationPermissionResult
import com.untangle.feature.todo.updateNotificationPermissionProperty
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
import com.untangle.feature.todo.presentation.contract.state.toUiState
import com.untangle.feature.todo.presentation.util.updateSchedule
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

private const val KEY_LAST_REQUEST_ID = "todo.lastRequestId"

@HiltViewModel
internal class TodoViewModel @Inject constructor(
    private val addTodoUseCase: AddTodoUseCase,
    private val toggleTodoUseCase: ToggleTodoUseCase,
    private val saveTodoEditUseCase: SaveTodoEditUseCase,
    private val todoRepository: TodoRepository,
    private val editingActivityRepository: EditingActivityRepository,
    private val checkFeedbackDueUseCase: CheckFeedbackDueUseCase,
    private val claimReviewPromptUseCase: ClaimReviewPromptUseCase,
    private val reportRepository: ReportRepository,
    private val analyticsHelper: AnalyticsHelper,
    private val crashReporter: CrashReporter,
    private val settingsPreferences: SettingsPreferencesDataSource,
    private val savedStateHandle: SavedStateHandle,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(TodoContract.State()) {

    /** plain map으로 충분한 이유: 모든 접근이 메인 디스패처(인텐트 처리 + [viewModelScope] 재개)다. */
    private val completionJobs = mutableMapOf<String, Job>()
    private var feedbackCheckJob: Job? = null
    private var addTodoInFlight = false
    private var actionSeq = 0L
    private var lastAction: LastAction? = null
    private val deletesInFlight = mutableSetOf<String>()
    private var pushPermissionChecked = false
    private var pushAnswerJob: Job? = null
    private var notificationPermission: Boolean? = null

    init {
        // 완료 행을 남기는 기준 날짜는 구독할 때 한 번 정해진다 — 앱을 켠 채 자정을 넘기면 어제 완료한 할 일이 다음 진입까지 남는다.
        todoRepository.observeInboxTasks(logicalToday())
            .map(TodoContract.Event::InboxLoaded)
            .onEach(::dispatch)
            .launchIn(viewModelScope)
        todoRepository.observeDoneHidden()
            .map(TodoContract.Event::DoneHiddenLoaded)
            .onEach(::dispatch)
            .launchIn(viewModelScope)
        // 시트 열림은 State가 쥐므로 바뀐 값만 신호로 옮긴다.
        uiState
            .map { it.isAddSheetVisible || it.edit != null }
            .distinctUntilChanged()
            .onEach { editingActivityRepository.setEditing(it) }
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        // viewModelScope는 이미 닫혔다.
        CoroutineScope(Dispatchers.IO).launch { editingActivityRepository.setEditing(false) }
        super.onCleared()
    }

    // 키는 처리 뒤에도 백스택에 남아 복원마다 같은 요청이 다시 들어온다. 열린 수정 시트의 초안은 저장하지 않고 버리고, 열린 추가 시트는 초안째 그대로 둔다(같은 프레임에 닫고 열어 컴포지션에서 빠지지 않는다).
    fun onExternalRequest(request: TodoRequest) {
        if (savedStateHandle.get<String>(KEY_LAST_REQUEST_ID) == request.id) return
        handleIntent(TodoContract.Intent.DismissSheets)
        when (request) {
            is TodoRequest.ShowInbox -> Unit
            is TodoRequest.Add -> handleIntent(TodoContract.Intent.OpenAddSheet)
        }
        savedStateHandle[KEY_LAST_REQUEST_ID] = request.id
        analyticsHelper.logTodoEntry(request)
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        if (currentState.selectedIds != null && intent.isIgnoredInSelection()) return
        when (intent) {
            // OS 권한은 광고성 수신에 동의한 사람에게만, 동의한 그 자리에서 묻는다. 답한 사람에게는 시트를 다시 띄우지 않는다.
            is TodoContract.Intent.CheckNotificationPermission -> {
                notificationPermission = intent.granted
                askPushPermissionIfIdle()
            }

            is TodoContract.Intent.NotificationPermissionChanged -> {
                notificationPermission = intent.granted
                analyticsHelper.updateNotificationPermissionProperty(intent.granted)
                askPushPermissionIfIdle()
            }

            TodoContract.Intent.AcceptPushPermission -> {
                answerPushPermission(consented = true)
            }

            TodoContract.Intent.DeclinePushPermission ->
                answerPushPermission(consented = false)

            is TodoContract.Intent.NotificationPermissionResult -> {
                analyticsHelper.logNotificationPermissionResult(intent.granted)
                analyticsHelper.updateNotificationPermissionProperty(intent.granted)
            }

            TodoContract.Intent.Enter -> viewModelScope.launch {
                val loaded = uiState.first { it.inbox !is TodoInboxUiState.Loading }
                val success = loaded.inbox as? TodoInboxUiState.Success
                analyticsHelper.logTaskListViewed(
                    visibleCount = success?.totalCount ?: 0,
                    activeCount = success?.active?.size ?: 0,
                    subtaskVisibleCount = success?.subtaskVisibleCount ?: 0,
                )
            }

            is TodoContract.Intent.ToggleDone ->
                currentState.items.firstOrNull { it.id == intent.id }?.let(::onToggleDone)

            is TodoContract.Intent.EditTodo -> {
                cancelFeedbackCheck()
                dispatch(TodoContract.Event.EditOpened(intent.id))
                analyticsHelper.logTaskDetailViewed(
                    taskId = intent.id,
                    isSample = isSampleTodo(intent.id),
                    isSplit = currentState.items.firstOrNull { it.id == intent.id }
                        ?.subtasks?.isNotEmpty(),
                )
                currentState.edit?.let { edit ->
                    analyticsHelper.logTodoEditOpened(edit.origin.id, edit.origin.isSample, edit.origin.subtasks.isNotEmpty())
                }
            }

            TodoContract.Intent.OpenAddSheet -> {
                cancelFeedbackCheck()
                dispatch(TodoContract.Event.AddSheetOpened)
            }

            TodoContract.Intent.DismissSheets -> {
                cancelFeedbackCheck()
                // 답하지 않고 떠나도 거절로 저장한다 — 서버는 답이 없는 상태를 받지 않는다.
                if (currentState.isPushPermissionSheetVisible) answerPushPermission(false)
                dispatch(TodoContract.Event.SheetsDismissed)
            }

            TodoContract.Intent.CloseAddSheet ->
                dispatch(TodoContract.Event.AddSheetClosed)

            is TodoContract.Intent.SubmitNewTodo -> {
                if (addTodoInFlight) return
                addTodoInFlight = true
                viewModelScope.launch {
                    try {
                        val id = addTodoUseCase(intent.title, intent.estimatedMinutes, intent.memo)
                        analyticsHelper.logTaskCreated(
                            taskId = id,
                            parentId = null,
                            isSample = false,
                            sizeAtCreation = intent.estimatedMinutes,
                            titleLength = intent.title.trim().length,
                            memoLength = intent.memo.orEmpty().trim().length,
                        )
                        uiState.first { state -> state.items.any { it.id == id } }
                        dispatch(TodoContract.Event.AddSheetClosed)
                        // 삽입이 Inbox 관찰에 반영된 뒤에 묻는다 — 앞에서 부르면 방금 적은 행을 못 본다.
                        askFeedbackIfIdle()
                    } finally {
                        addTodoInFlight = false
                    }
                }
            }

            TodoContract.Intent.OpenMenu -> {
                cancelFeedbackCheck()
                dispatch(TodoContract.Event.MenuOpened)
            }

            TodoContract.Intent.CloseMenu ->
                dispatch(TodoContract.Event.MenuClosed)

            TodoContract.Intent.ToggleDoneHidden -> {
                dispatch(TodoContract.Event.MenuClosed)
                toggleDoneHidden()
            }

            TodoContract.Intent.NavigateToNotice -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.NavigateToNotice)
            }

            TodoContract.Intent.NavigateToSettings -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.NavigateToSettings)
            }

            is TodoContract.Intent.ToggleExpand ->
                dispatch(TodoContract.Event.ExpandToggled(intent.id))

            // 화면은 놓은 순서를 들고 기다리고, 상태는 Room 재방출로만 바뀐다.
            is TodoContract.Intent.ReorderInbox ->
                viewModelScope.launch {
                    runCatchingCancellable { todoRepository.reorder(intent.ids) }
                        .onFailure { crashReporter.recordException(it) }
                }

            is TodoContract.Intent.ToggleSubtask ->
                currentState.items.firstNotNullOfOrNull { todo -> todo.subtasks.firstOrNull { it.id == intent.id } }
                    ?.let(::onToggleSubtask)

            TodoContract.Intent.CloseEdit ->
                dispatch(TodoContract.Event.EditClosed)

            is TodoContract.Intent.DraftTitleChanged ->
                updateDraft { it.copy(title = intent.title) }

            is TodoContract.Intent.DraftMemoChanged ->
                updateDraft { it.copy(memo = intent.memo.ifEmpty { null }) }

            is TodoContract.Intent.DraftMinutesChanged ->
                updateDraft { it.copy(estimatedMinutes = intent.minutes) }

            is TodoContract.Intent.DraftScheduleChanged ->
                updateDraft { draft ->
                    draft.updateSchedule { it.withSchedule(intent.day, intent.startTime, intent.remindBeforeMinutes) }
                }

            is TodoContract.Intent.DraftReminderBeforeChanged ->
                updateDraft { draft -> draft.updateSchedule { it.withReminderBefore(intent.minutes) } }

            // 시트 안의 완료 토글은 지연 커밋([completionJobs])을 타지 않는다 — 초안이라 쓰기가 없다.
            TodoContract.Intent.DraftToggleDone ->
                updateDraft {
                    it.copy(status = if (it.status == TaskStatus.DONE) TaskStatus.ACTIVE else TaskStatus.DONE)
                }

            is TodoContract.Intent.DraftAddSubtask -> {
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

            is TodoContract.Intent.DraftUpdateSubtaskTitle ->
                updateDraft { draft ->
                    draft.mapSubtask(intent.id) { it.copy(title = intent.title) }
                }

            is TodoContract.Intent.DraftToggleSubtask ->
                updateDraft { draft ->
                    draft.mapSubtask(intent.id) { it.copy(isDone = !it.isDone) }
                }

            is TodoContract.Intent.DraftDeleteSubtask ->
                updateDraft { draft ->
                    draft.copy(subtasks = draft.subtasks.filterNot { it.id == intent.id })
                }

            is TodoContract.Intent.DraftReorderSubtasks ->
                updateDraft { draft -> draft.copy(subtasks = draft.subtasks.sortedBy { intent.ids.indexOf(it.id) }) }

            TodoContract.Intent.SaveEdit ->
                commitEditAndClose()

            TodoContract.Intent.RequestCloseEdit ->
                if (currentState.edit?.isDirty == true) {
                    dispatch(TodoContract.Event.DiscardPromptOpened)
                } else {
                    dispatch(TodoContract.Event.EditClosed)
                }

            TodoContract.Intent.ConfirmDiscard ->
                dispatch(TodoContract.Event.EditClosed)

            TodoContract.Intent.DismissDiscardPrompt ->
                dispatch(TodoContract.Event.DiscardPromptClosed)

            TodoContract.Intent.OpenChat ->
                setSideEffect(TodoContract.SideEffect.NavigateToChat.Open(source = "empty_state"))

            TodoContract.Intent.SplitTodo -> {
                // 샘플은 서버에 없어 AI가 쪼갤 수 없다 — 시트도 버튼을 그리지 않는다.
                if (currentState.edit?.origin?.isSample != false) return
                // AI가 붙일 하위작업이 초안을 덮지 않도록 먼저 커밋한다. 편집 시트를 닫는 것도 필수 —
                // 열린 ModalBottomSheet은 자체 window라 채팅 탭으로 넘어가는 동안 그 위를 덮는다.
                val source = if (currentState.edit?.draft?.subtasks?.isNotEmpty() == true) {
                    "detail_split_more"
                } else {
                    "detail_split"
                }
                commitEditAndClose()?.let {
                    setSideEffect(TodoContract.SideEffect.NavigateToChat.SplitTask(taskId = it, source = source))
                }
            }

            TodoContract.Intent.StartFocusTimer -> {
                val id = commitEditAndClose()
                id?.let { setSideEffect(TodoContract.SideEffect.NavigateToTimer(taskId = it)) }
            }

            is TodoContract.Intent.SendFeedback -> viewModelScope.launch {
                dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Sending))
                val sent = runCatchingCancellable { reportRepository.send(intent.text) }.isSuccess
                if (sent) {
                    analyticsHelper.logInboxFeedbackSent(
                        textLength = intent.text.trim().take(ReportRepository.MAX_INPUT_LENGTH).length,
                    )
                }
                // 보내는 중에 닫았으면 결과로 시트를 되살리지 않는다 — 전송 자체는 이미 나갔다.
                if (currentState.feedbackStage == null) return@launch
                if (sent) {
                    dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Done))
                } else {
                    dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Ask))
                    setSideEffect(
                        TodoContract.SideEffect.ShowMessage(uiText(R.string.todo_feedback_send_failure)),
                    )
                }
            }

            TodoContract.Intent.CheckFeedbackDue ->
                askFeedbackIfIdle(orReview = true)

            TodoContract.Intent.CloseFeedbackSheet ->
                dispatch(TodoContract.Event.FeedbackStageChanged(null))

            TodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.edit?.origin?.id
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { todoRepository.delete(it) } }
            }

            is TodoContract.Intent.OpenSwipe ->
                dispatch(TodoContract.Event.SwipeOpened(intent.id))

            TodoContract.Intent.CloseSwipe ->
                dispatch(TodoContract.Event.SwipeClosed)

            is TodoContract.Intent.OpenDateSheet -> {
                cancelFeedbackCheck()
                dispatch(TodoContract.Event.DateSheetOpened(intent.id))
            }

            TodoContract.Intent.CloseDateSheet ->
                dispatch(TodoContract.Event.DateSheetClosed)

            is TodoContract.Intent.ConfirmDateSheet -> {
                val state = currentState
                val isBatch = state.isSelectionDateSheetVisible
                val targets = if (isBatch) {
                    state.items.filter { it.id in state.selectedIds.orEmpty() }
                } else {
                    listOfNotNull(state.items.firstOrNull { it.id == state.dateSheetTodoId })
                }
                dispatch(TodoContract.Event.DateSheetClosed)
                if (isBatch && targets.isNotEmpty()) dispatch(TodoContract.Event.SelectionEnded)
                moveToDay(targets, intent.day, intent.startTime, intent.remindBeforeMinutes)
            }

            is TodoContract.Intent.SwipeDelete -> {
                dispatch(TodoContract.Event.SwipeClosed)
                // 닫히는 버튼을 한 번 더 누르면 지울 행이 없는 삭제가 앞 삭제의 실행 취소를 밀어낸다 — 앞 쓰기가 끝나기 전에도 막는다.
                if (intent.id in deletesInFlight || (lastAction as? LastAction.Deleted)?.todoIds?.contains(intent.id) == true) return
                startDelete(listOf(intent.id)) { todoRepository.delete(intent.id) }
            }

            is TodoContract.Intent.Undo ->
                undo(intent.actionId)

            is TodoContract.Intent.UndoClosed ->
                if (currentState.undoActionId == intent.actionId) {
                    lastAction = null
                    dispatch(TodoContract.Event.UndoActionChanged(null))
                }

            TodoContract.Intent.StartSelection -> {
                lastAction = null
                dispatch(TodoContract.Event.SelectionStarted)
                setSideEffect(TodoContract.SideEffect.DismissUndo)
            }

            TodoContract.Intent.EndSelection ->
                dispatch(TodoContract.Event.SelectionEnded)

            is TodoContract.Intent.ToggleSelected -> {
                val selected = currentState.selectedIds ?: return
                if (currentState.visibleItems.none { it.id == intent.id }) return
                dispatch(
                    TodoContract.Event.SelectionChanged(
                        if (intent.id in selected) selected - intent.id else selected + intent.id,
                    ),
                )
            }

            TodoContract.Intent.ToggleSelectAll -> {
                val selected = currentState.selectedIds ?: return
                val visible = currentState.visibleItems.map { it.id }.toSet()
                dispatch(
                    TodoContract.Event.SelectionChanged(
                        if (selected.containsAll(visible)) emptySet() else visible,
                    ),
                )
            }

            TodoContract.Intent.OpenSelectionDateSheet ->
                if (!currentState.selectedIds.isNullOrEmpty()) {
                    dispatch(TodoContract.Event.SelectionDateSheetOpened)
                }

            TodoContract.Intent.DeleteSelected -> {
                val ids = currentState.selectedIds?.toList().orEmpty()
                if (ids.isEmpty()) return
                dispatch(TodoContract.Event.SelectionEnded)
                startDelete(ids) { todoRepository.deleteAll(ids) }
            }

            TodoContract.Intent.SendSelectedToChat -> {
                val ids = currentState.selectionChatIds
                if (ids.isEmpty()) return
                dispatch(TodoContract.Event.SelectionEnded)
                setSideEffect(
                    TodoContract.SideEffect.NavigateToChat.AttachTasks(taskIds = ids.take(CHAT_TASK_LIMIT), source = "todo_select"),
                )
            }
        }
    }

    private fun moveToDay(todos: List<Todo>, day: LocalDate, startTime: LocalTime?, remindBeforeMinutes: Int?) {
        if (todos.isEmpty()) return
        val remindAts = todos.associate { todo ->
            todo.id to if (startTime == null) {
                // 시작 시각이 없으면 알림 시각의 기준이 없어 지금 알림을 그대로 둔다.
                todo.remindAt
            } else {
                remindBeforeMinutes?.let { day.atWallClock(startTime).minus(Duration.ofMinutes(it.toLong())) }
            }
        }
        startAction { actionId ->
            val rejected = todoRepository.setSchedules(day, startTime, remindAts)
            val moved = todos.map { todo ->
                val remindAtAfter = remindAts.getValue(todo.id).takeIf { todo.id !in rejected }
                analyticsHelper.logReminderChanged(todo.id, todo.isSample, before = todo.remindAt, after = remindAtAfter)
                MovedTodo(todo.id, todo.isSample, todo.remindAt, remindAtAfter)
            }
            LastAction.Moved(actionId, moved) to
                TodoContract.UndoMessage.Moved(day, isReminderRejected = rejected.isNotEmpty(), count = todos.size)
        }
    }

    /**
     * [undoActionId][TodoContract.State.undoActionId]를 쓰기 **전에** 세운다 — 쓰는 동안 온 다음 동작이 id를 이어받아야
     * 늦게 끝난 앞 쓰기가 스낵바를 띄우지 않는다.
     */
    private fun startAction(write: suspend (actionId: Long) -> Pair<LastAction, TodoContract.UndoMessage>) {
        val actionId = ++actionSeq
        lastAction = null
        dispatch(TodoContract.Event.UndoActionChanged(actionId))
        viewModelScope.launch {
            val (action, message) = runCatchingCancellable { withContext(NonCancellable) { write(actionId) } }
                .getOrElse {
                    // 앞 스낵바는 위에서 lastAction이 비어 눌러도 되돌리지 못하니 닫는다. 새 동작이 대기를 이어받았으면 건드리지 않는다.
                    if (currentState.undoActionId == actionId) {
                        dispatch(TodoContract.Event.UndoActionChanged(null))
                        setSideEffect(TodoContract.SideEffect.DismissUndo)
                    }
                    return@launch
                }
            if (currentState.undoActionId != actionId) return@launch
            lastAction = action
            setSideEffect(TodoContract.SideEffect.ShowUndo(actionId, message))
        }
    }

    private fun startDelete(ids: List<String>, write: suspend () -> String) {
        deletesInFlight += ids
        startAction { actionId ->
            val deletedAt = try {
                write()
            } finally {
                deletesInFlight -= ids.toSet()
            }
            LastAction.Deleted(actionId, ids, deletedAt) to TodoContract.UndoMessage.Deleted(count = ids.size)
        }
    }

    private fun undo(actionId: Long) {
        val action = lastAction?.takeIf { it.id == actionId } ?: return
        lastAction = null
        viewModelScope.launch {
            withContext(NonCancellable) {
                when (action) {
                    is LastAction.Moved -> {
                        val rejected = todoRepository.setSchedules(
                            null,
                            null,
                            action.todos.associate { it.todoId to it.remindAtBefore },
                        )
                        action.todos.forEach { moved ->
                            analyticsHelper.logReminderChanged(
                                moved.todoId,
                                moved.isSample,
                                before = moved.remindAtAfter,
                                after = moved.remindAtBefore.takeIf { moved.todoId !in rejected },
                            )
                        }
                    }
                    is LastAction.Deleted -> todoRepository.restoreAll(action.todoIds, action.deletedAt)
                }
            }
            if (currentState.undoActionId == actionId) dispatch(TodoContract.Event.UndoActionChanged(null))
        }
    }

    private fun updateDraft(transform: (Todo) -> Todo) {
        val draft = currentState.edit?.draft ?: return
        dispatch(TodoContract.Event.DraftChanged(transform(draft)))
    }

    private fun Todo.mapSubtask(subtaskId: String, transform: (Subtask) -> Subtask): Todo =
        copy(subtasks = subtasks.map { if (it.id == subtaskId) transform(it) else it })

    /** 커밋과 닫기는 늘 함께 간다 — 초안은 시트와 함께 사라진다. @return 닫힌 시트의 대상 id. */
    private fun commitEditAndClose(): String? {
        val edit = currentState.edit
        dispatch(TodoContract.Event.EditClosed)
        if (edit != null) {
            viewModelScope.launch {
                val saved = saveTodoEditUseCase(edit.origin, edit.draft)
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
                analyticsHelper.logReminderChanged(
                    taskId = edit.origin.id,
                    isSample = edit.origin.isSample,
                    before = edit.origin.remindAt,
                    after = saved.remindAt,
                )
                // 저장소가 지난 알림을 거절하면 저장 결과에서만 알림이 빠진다.
                if (edit.draft.remindAt != null && saved.remindAt == null) {
                    setSideEffect(TodoContract.SideEffect.ShowMessage(uiText(R.string.todo_snackbar_reminder_past)))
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

    // 상태는 스토어 관찰(DoneHiddenLoaded)로만 바뀐다 — 낙관적 갱신 없음.
    private fun toggleDoneHidden() {
        val hidden = !currentState.isDoneHidden
        viewModelScope.launch {
            runCatchingCancellable { todoRepository.setDoneHidden(hidden) }
                .onFailure { crashReporter.recordException(it) }
        }
    }

    private fun onToggleDone(todo: Todo) {
        if (todo.status != TaskStatus.ACTIVE) {
            viewModelScope.launch {
                commitStatusChange(todo.id, from = todo.status, to = TaskStatus.ACTIVE) { toggleTodoUseCase(todo) }
            }
            return
        }
        deferCompletion(todo.id) {
            commitStatusChange(todo.id, from = TaskStatus.ACTIVE, to = TaskStatus.DONE) { toggleTodoUseCase(todo) }
        }
    }

    /** Inbox 스냅샷에 없으면 false — 계측 기본값이지 비샘플 단정이 아니다. */
    private fun isSampleTodo(todoId: String): Boolean =
        currentState.items.firstOrNull { it.id == todoId }?.isSample ?: false

    private fun onToggleSubtask(subtask: Subtask) {
        if (subtask.isDone) {
            viewModelScope.launch {
                commitStatusChange(subtask.id, from = TaskStatus.DONE, to = TaskStatus.ACTIVE) {
                    toggleTodoUseCase(subtask.id, currentlyDone = true)
                }
            }
            return
        }
        deferCompletion(subtask.id) {
            val logParentCompleted = statusChangedLogger(
                subtask.parentId,
                from = TaskStatus.ACTIVE,
                to = TaskStatus.DONE,
            )
            commitStatusChange(subtask.id, from = TaskStatus.ACTIVE, to = TaskStatus.DONE) {
                // 마지막 하위를 끝내면 부모도 완료된다 — 그 이벤트가 없으면 당일 완료율의 분자에서 부모가 빠진다.
                if (toggleTodoUseCase(subtask.id, currentlyDone = false)) logParentCompleted()
            }
        }
    }

    /**
     * 전이 전 스냅샷을 잡고 쓰기 성공 후 기록한다. 취소·실패는 완료로 세지 않으며
     * Room 재방출이 완료 수나 이전 상태를 사후값으로 바꾸지 못한다.
     *
     * @param from 스냅샷에 없는 행일 때만 쓰이는 폴백 — 목록에 있으면 그 행의 실제 상태가 이긴다.
     */
    private suspend fun commitStatusChange(
        id: String,
        from: TaskStatus,
        to: TaskStatus,
        commit: suspend () -> Unit,
    ) {
        val logStatusChanged = statusChangedLogger(id, from, to)
        commit()
        logStatusChanged()
    }

    /**
     * 스냅샷은 지금 뜨고 전송은 돌려준 람다가 한다 — 쓰기가 성공한 뒤에만 찍어야 하는 경로(하위 완료로
     * 함께 완료된 부모)가 전이 전 값을 실을 수 있게.
     *
     * @param from 스냅샷에 없는 행일 때만 쓰이는 폴백 — 목록에 있으면 그 행의 실제 상태가 이긴다.
     */
    private fun statusChangedLogger(
        id: String,
        from: TaskStatus,
        to: TaskStatus,
    ): () -> Unit {
        val items = currentState.items
        val parent = items.firstOrNull { it.id == id }
        val step = if (parent == null) {
            items.firstNotNullOfOrNull { p -> p.subtasks.firstOrNull { it.id == id } }
        } else {
            null
        }
        val owner = parent ?: items.firstOrNull { p -> p.subtasks.any { it.id == id } }
        val isSample = owner?.isSample ?: false
        val stepStatus = step?.let { if (it.isDone) TaskStatus.DONE else TaskStatus.ACTIVE }
        val resolvedFrom = parent?.status ?: stepStatus ?: from
        val sizeAtCreation = parent?.estimatedMinutes ?: step?.estimatedMinutes
        // 하위 행의 자식 수는 0이고 부모의 수를 빌려 오지 않는다 — 둘 다 못 찾으면 null(모름).
        val subtaskCount = parent?.subtasks?.size ?: step?.let { 0 }
        val completedSubtasks = parent?.subtasks?.count { it.isDone } ?: step?.let { 0 }
        return {
            analyticsHelper.logTaskStatusChanged(
                taskId = id,
                parentId = step?.parentId,
                isSample = isSample,
                from = resolvedFrom,
                to = to,
                sizeAtCreation = sizeAtCreation,
                subtaskCount = subtaskCount,
                completedSubtasks = completedSubtasks,
            )
        }
    }

    /**
     * 즉시 쓰면 SSOT 재방출이 같은 프레임에 체크와 행 이동을 겹쳐 완료가 보이지 않는다.
     * 창 안 재탭 = 취소(쓴 것이 없어 롤백 불필요).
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
            commit()
            completionJobs -= id
        }
    }

    override fun reduce(state: TodoContract.State, event: TodoContract.Event): TodoContract.State =
        when (event) {
            is TodoContract.Event.InboxLoaded -> {
                // 방출마다 Success를 새로 만들므로 사용자 상호작용 값은 이전 Success에서 이어받는다.
                val previous = state.inbox as? TodoInboxUiState.Success
                state.copy(
                    inbox = event.todos.toUiState(
                        collapsedIds = previous?.collapsedIds.orEmpty(),
                        // 커밋 관찰 = 이 교집합 프룬(그 방출이 곧 커밋). 사라진 행의 id도 함께 떨어진다.
                        completingIds = previous?.completingIds.orEmpty().intersect(event.todos.incompleteIds()),
                    ),
                    // 대상이 목록에서 사라지면(삭제/보관) 시트도 접는다. 완료 행도 찾는 범위다 — 활성만 보면 시트 안에서
                    // 완료한 할 일이 시트를 스스로 닫는다. 스냅샷·초안은 갱신하지 않는다 — 재방출이 편집 중인 값을 덮는다.
                    edit = state.edit?.takeIf { edit -> event.todos.any { it.id == edit.origin.id } },
                    swipeOpenId = state.swipeOpenId?.takeIf { id -> event.todos.any { it.id == id } },
                    dateSheetTodoId = state.dateSheetTodoId?.takeIf { id -> event.todos.any { it.id == id } },
                ).pruneSelection()
            }

            is TodoContract.Event.CompletionStarted ->
                state.updateSuccess { it.copy(completingIds = it.completingIds + event.id) }

            is TodoContract.Event.CompletionCancelled ->
                state.updateSuccess { it.copy(completingIds = it.completingIds - event.id) }

            TodoContract.Event.AddSheetOpened -> state.copy(
                isAddSheetVisible = true,
                isMenuVisible = false,
                edit = null,
                feedbackStage = null,
                swipeOpenId = null,
                dateSheetTodoId = null,
                selectedIds = null,
                isSelectionDateSheetVisible = false,
            )
            TodoContract.Event.AddSheetClosed -> state.copy(isAddSheetVisible = false)
            TodoContract.Event.SheetsDismissed -> state.copy(
                isAddSheetVisible = false,
                isMenuVisible = false,
                edit = null,
                feedbackStage = null,
                swipeOpenId = null,
                dateSheetTodoId = null,
                selectedIds = null,
                isSelectionDateSheetVisible = false,
                isPushPermissionSheetVisible = false,
            )

            is TodoContract.Event.PushPermissionSheetChanged -> state.copy(isPushPermissionSheetVisible = event.visible)

            TodoContract.Event.MenuOpened -> state.copy(isMenuVisible = true)
            TodoContract.Event.MenuClosed -> state.copy(isMenuVisible = false)

            is TodoContract.Event.DoneHiddenLoaded -> state.copy(isDoneHidden = event.hidden).pruneSelection()

            is TodoContract.Event.ExpandToggled -> state.updateSuccess {
                it.copy(
                    collapsedIds = if (event.id in it.collapsedIds) {
                        it.collapsedIds - event.id
                    } else {
                        it.collapsedIds + event.id
                    },
                )
            }

            is TodoContract.Event.EditOpened -> {
                val origin = state.items.firstOrNull { it.id == event.id }
                state.copy(
                    isAddSheetVisible = false,
                    isMenuVisible = false,
                    edit = origin?.let { EditSheetUiState(origin = it, draft = it) },
                    feedbackStage = null,
                    swipeOpenId = null,
                    dateSheetTodoId = null,
                )
            }

            TodoContract.Event.EditClosed -> state.copy(edit = null)

            is TodoContract.Event.DraftChanged ->
                state.copy(edit = state.edit?.copy(draft = event.draft))

            TodoContract.Event.DiscardPromptOpened ->
                state.copy(edit = state.edit?.copy(isDiscardDialogVisible = true))

            TodoContract.Event.DiscardPromptClosed ->
                state.copy(edit = state.edit?.copy(isDiscardDialogVisible = false))

            is TodoContract.Event.FeedbackStageChanged -> state.copy(feedbackStage = event.stage)

            is TodoContract.Event.SwipeOpened -> state.copy(swipeOpenId = event.id)
            TodoContract.Event.SwipeClosed -> state.copy(swipeOpenId = null)

            is TodoContract.Event.DateSheetOpened -> state.copy(dateSheetTodoId = event.id, swipeOpenId = null)
            TodoContract.Event.DateSheetClosed -> state.copy(dateSheetTodoId = null, isSelectionDateSheetVisible = false)

            is TodoContract.Event.UndoActionChanged -> state.copy(undoActionId = event.actionId)

            TodoContract.Event.SelectionStarted -> state.copy(
                selectedIds = emptySet(),
                isMenuVisible = false,
                swipeOpenId = null,
                undoActionId = null,
            ).updateSuccess { success ->
                val withSubtasks = success.active.filter { it.subtasks.isNotEmpty() }.map { it.id }
                success.copy(collapsedIds = success.collapsedIds + withSubtasks)
            }

            TodoContract.Event.SelectionEnded -> state.copy(selectedIds = null, isSelectionDateSheetVisible = false)

            is TodoContract.Event.SelectionChanged -> state.copy(selectedIds = event.ids)

            TodoContract.Event.SelectionDateSheetOpened -> state.copy(isSelectionDateSheetVisible = true)
        }

    // 다른 시트가 떠 있으면 다음 화면 복귀에서 다시 시도한다.
    private fun askPushPermissionIfIdle() {
        if (pushPermissionChecked || !currentState.isFeedbackSurfaceIdle) return
        pushPermissionChecked = true
        viewModelScope.launch {
            if (settingsPreferences.pushEnabled.first() != null) return@launch
            if (currentState.isFeedbackSurfaceIdle) {
                cancelFeedbackCheck()
                dispatch(TodoContract.Event.PushPermissionSheetChanged(visible = true))
            } else {
                pushPermissionChecked = false
            }
        }
    }

    // 저장이 실패하면 시트를 남겨 다시 답하게 하고, 권한도 묻지 않는다. 먼저 누른 답이 저장되는 중이면 떠날 때의 거절이 덮지 않는다.
    private fun answerPushPermission(consented: Boolean) {
        if (pushAnswerJob?.isActive == true) return
        pushAnswerJob = viewModelScope.launch {
            runCatchingCancellable { settingsPreferences.setPushEnabled(consented) }
                .onSuccess {
                    dispatch(TodoContract.Event.PushPermissionSheetChanged(visible = false))
                    // 요청 횟수는 세지 않는다. 두 번 거부하면 OS가 대화상자 없이 거부를 돌려준다.
                    // null(런타임 권한이 없는 OS)이면 Route가 앱 알림 차단 여부를 보고 설정 안내를 띄운다.
                    if (consented && notificationPermission != true) {
                        setSideEffect(TodoContract.SideEffect.RequestNotificationPermission)
                    }
                }
                .onFailure { error ->
                    crashReporter.recordException(error)
                    // 떠나며 닫힌 시트는 다음 화면 복귀에서 다시 묻는다.
                    pushPermissionChecked = false
                }
        }
    }

    /**
     * 다른 시트·메뉴가 떠 있으면 청하지 않는다 — 시트 둘이 겹치고, 그 상태로 마커를 박으면 보지도
     * 못한 요청이 소진된다. 알림 탭으로 상세 시트가 열린 진입이 그 자리다.
     *
     * 유휴 판정은 판정 **뒤에** 한 번 더 한다 — [checkFeedbackDueUseCase] 가 중단된 사이 사용자가 연
     * 시트 위로 피드백 시트가 겹쳐 뜨면, 그것을 닫아야 원래 시트가 다시 보인다.
     *
     * [orReview]면 피드백을 청하지 않은 진입에서 스토어 리뷰를 청한다 — 한 진입에 둘을 겹쳐 띄우지 않는다.
     */
    private fun askFeedbackIfIdle(orReview: Boolean = false) {
        if (!currentState.isFeedbackSurfaceIdle) return
        feedbackCheckJob?.cancel()
        feedbackCheckJob = viewModelScope.launch {
            if (checkFeedbackDueUseCase()) {
                if (currentState.isFeedbackSurfaceIdle) dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Ask))
            } else if (
                orReview &&
                currentState.isFeedbackSurfaceIdle &&
                // 리뷰 요청은 부수 작업이라 판정 실패는 건너뛴다.
                runCatchingCancellable { claimReviewPromptUseCase() }.getOrDefault(false)
            ) {
                setSideEffect(TodoContract.SideEffect.RequestInAppReview)
            }
        }
    }

    private fun cancelFeedbackCheck() {
        feedbackCheckJob?.cancel()
        feedbackCheckJob = null
    }

    private fun TodoContract.Intent.isIgnoredInSelection(): Boolean = when (this) {
        is TodoContract.Intent.ToggleDone,
        is TodoContract.Intent.EditTodo,
        is TodoContract.Intent.ToggleExpand,
        is TodoContract.Intent.ReorderInbox,
        is TodoContract.Intent.ToggleSubtask,
        is TodoContract.Intent.OpenSwipe,
        is TodoContract.Intent.OpenDateSheet,
        is TodoContract.Intent.SwipeDelete,
        -> true
        TodoContract.Intent.Enter,
        is TodoContract.Intent.CheckNotificationPermission,
        is TodoContract.Intent.NotificationPermissionChanged,
        is TodoContract.Intent.NotificationPermissionResult,
        TodoContract.Intent.AcceptPushPermission,
        TodoContract.Intent.DeclinePushPermission,
        TodoContract.Intent.OpenAddSheet,
        TodoContract.Intent.DismissSheets,
        TodoContract.Intent.CloseAddSheet,
        is TodoContract.Intent.SubmitNewTodo,
        TodoContract.Intent.OpenMenu,
        TodoContract.Intent.CloseMenu,
        TodoContract.Intent.ToggleDoneHidden,
        TodoContract.Intent.NavigateToNotice,
        TodoContract.Intent.NavigateToSettings,
        TodoContract.Intent.OpenChat,
        TodoContract.Intent.CheckFeedbackDue,
        is TodoContract.Intent.DraftTitleChanged,
        is TodoContract.Intent.DraftMemoChanged,
        is TodoContract.Intent.DraftMinutesChanged,
        is TodoContract.Intent.DraftScheduleChanged,
        is TodoContract.Intent.DraftReminderBeforeChanged,
        TodoContract.Intent.DraftToggleDone,
        is TodoContract.Intent.DraftAddSubtask,
        is TodoContract.Intent.DraftUpdateSubtaskTitle,
        is TodoContract.Intent.DraftToggleSubtask,
        is TodoContract.Intent.DraftDeleteSubtask,
        is TodoContract.Intent.DraftReorderSubtasks,
        TodoContract.Intent.SaveEdit,
        TodoContract.Intent.RequestCloseEdit,
        TodoContract.Intent.ConfirmDiscard,
        TodoContract.Intent.DismissDiscardPrompt,
        TodoContract.Intent.CloseEdit,
        TodoContract.Intent.SplitTodo,
        TodoContract.Intent.StartFocusTimer,
        TodoContract.Intent.DeleteFromEdit,
        is TodoContract.Intent.SendFeedback,
        TodoContract.Intent.CloseFeedbackSheet,
        TodoContract.Intent.CloseSwipe,
        TodoContract.Intent.CloseDateSheet,
        is TodoContract.Intent.ConfirmDateSheet,
        is TodoContract.Intent.Undo,
        is TodoContract.Intent.UndoClosed,
        TodoContract.Intent.StartSelection,
        TodoContract.Intent.EndSelection,
        is TodoContract.Intent.ToggleSelected,
        TodoContract.Intent.ToggleSelectAll,
        TodoContract.Intent.OpenSelectionDateSheet,
        TodoContract.Intent.DeleteSelected,
        TodoContract.Intent.SendSelectedToChat,
        -> false
    }

    private fun TodoContract.State.pruneSelection(): TodoContract.State {
        val selected = selectedIds ?: return this
        val visibleIds = visibleItems.mapTo(mutableSetOf()) { it.id }
        if (visibleIds.isEmpty()) return copy(selectedIds = null, isSelectionDateSheetVisible = false)
        val pruned = selected.filterTo(mutableSetOf()) { it in visibleIds }
        return copy(
            selectedIds = pruned,
            isSelectionDateSheetVisible = isSelectionDateSheetVisible && pruned.isNotEmpty(),
        )
    }

    private fun TodoContract.State.updateSuccess(
        transform: (TodoInboxUiState.Success) -> TodoInboxUiState.Success,
    ): TodoContract.State =
        (inbox as? TodoInboxUiState.Success)?.let { copy(inbox = transform(it)) } ?: this

    /** 지연 커밋 마크는 id가 여기 있는 동안만 산다. */
    private fun List<Todo>.incompleteIds(): Set<String> {
        val ids = mutableSetOf<String>()
        for (parent in this) {
            if (parent.status == TaskStatus.ACTIVE) ids += parent.id
            // 완료된 부모의 하위도 센다: 상세 시트가 방금 완료된 부모에 열린 채 하위를 체크할 수 있다.
            parent.subtasks.forEach { if (!it.isDone) ids += it.id }
        }
        return ids
    }

    internal companion object {
        /** 레퍼런스 녹화 실측(체크 채움 ~0.2s + 유지 ~0.3s)을 반올림한 값. */
        const val COMPLETION_HOLD_MS = 200L

        /** 채팅 한 메시지에 담을 수 있는 할 일 토큰 수. */
        const val CHAT_TASK_LIMIT = 10
    }
}

private sealed interface LastAction {
    val id: Long
    val todoIds: List<String>

    data class Moved(override val id: Long, val todos: List<MovedTodo>) : LastAction {
        override val todoIds: List<String> = todos.map { it.todoId }
    }

    data class Deleted(
        override val id: Long,
        override val todoIds: List<String>,
        val deletedAt: String,
    ) : LastAction
}

/** [remindAtAfter]는 쓰기가 실제로 남긴 알림이다 — 지난 시각이라 거절되면 null(알림이 해제된다). */
private data class MovedTodo(
    val todoId: String,
    val isSample: Boolean,
    val remindAtBefore: Instant?,
    val remindAtAfter: Instant?,
)
