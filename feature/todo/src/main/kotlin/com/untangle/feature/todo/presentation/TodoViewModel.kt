package com.untangle.feature.todo.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.atLogicalToday
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.ArchiveRoute
import com.untangle.core.navigation.ChatRoute
import com.untangle.core.navigation.SettingsRoute
import com.untangle.core.navigation.TimerRoute
import com.untangle.feature.todo.R
import com.untangle.feature.todo.PickedKind
import com.untangle.feature.todo.RenegotiationAnswer
import com.untangle.feature.todo.TaskStatusSource
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.domain.usecase.AddTodoUseCase
import com.untangle.feature.todo.domain.usecase.CheckFeedbackDueUseCase
import com.untangle.feature.todo.domain.usecase.SaveTodoEditUseCase
import com.untangle.feature.todo.domain.usecase.ToggleTodoUseCase
import com.untangle.feature.todo.logHomeFeedbackSent
import com.untangle.feature.todo.logHomeViewChanged
import com.untangle.feature.todo.logNextPicked
import com.untangle.feature.todo.logNowCardRenegotiated
import com.untangle.feature.todo.logNowCardSwapped
import com.untangle.feature.todo.logReminderChanged
import com.untangle.feature.todo.logTaskCreated
import com.untangle.feature.todo.logTaskDetailViewed
import com.untangle.feature.todo.logTaskEdited
import com.untangle.feature.todo.logTaskListViewed
import com.untangle.feature.todo.logTaskStatusChanged
import com.untangle.feature.todo.logTodoEditOpened
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.RenegotiationChoice
import com.untangle.feature.todo.presentation.contract.state.ActionUiState
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.PickCandidateUiState
import com.untangle.feature.todo.presentation.contract.state.PickSheetUiState
import com.untangle.feature.todo.presentation.contract.state.RenegotiateSheetUiState
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import com.untangle.feature.todo.presentation.contract.state.actionQueue
import com.untangle.feature.todo.presentation.contract.state.toUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
internal class TodoViewModel @Inject constructor(
    private val addTodoUseCase: AddTodoUseCase,
    private val toggleTodoUseCase: ToggleTodoUseCase,
    private val saveTodoEditUseCase: SaveTodoEditUseCase,
    private val todoRepository: TodoRepository,
    private val checkFeedbackDueUseCase: CheckFeedbackDueUseCase,
    private val feedbackRepository: FeedbackRepository,
    private val chatAutoOpenGate: ChatAutoOpenGate,
    private val analyticsHelper: AnalyticsHelper,
) : BaseViewModel<TodoContract.State, TodoContract.Intent, TodoContract.Event, TodoContract.SideEffect>(TodoContract.State()) {

    /** plain map으로 충분한 이유: 모든 접근이 메인 디스패처(인텐트 처리 + [viewModelScope] 재개)다. */
    private val completionJobs = mutableMapOf<String, Job>()
    private var feedbackCheckJob: Job? = null
    private var addTodoInFlight = false

    /**
     * 마지막으로 요청한 뷰 모드. DataStore 왕복이 끝나기 전에는 [currentState] 가 아직 옛 값이라,
     * 이것 없이 연타하면 두 번째 입력이 \'같은 값\' 으로 버려지거나 같은 전환이 두 번 찍힌다.
     */
    private var requestedViewMode: HomeViewMode? = null

    /**
     * 답을 받아 0 으로 돌리기로 한 행동. DataStore 왕복 전에는 [currentState] 에 옛 횟수가 남아,
     * 그 사이에 한 번 더 뒤로 보내면 방금 답한 시트가 곧바로 다시 뜬다.
     */
    private val pendingSentBackClears = mutableSetOf<String>()

    init {
        // 두 스트림을 한 방출로 합친다 — 따로 받으면 덮어쓰기 값이 먼저 와서 아직 없는 행동을
        // 가리키거나, 할 일이 먼저 와서 방금 바꾼 지금·다음이 한 프레임 동안 파생 값으로 튄다.
        combine(
            todoRepository.observeHomeTasks(),
            todoRepository.observeHomeCardState(),
            TodoContract.Event::HomeLoaded,
        )
            .onEach { event ->
                if (event.cardState.viewMode == requestedViewMode) requestedViewMode = null
                pendingSentBackClears.removeAll { it !in event.cardState.sentBackCounts }
                val openSheet = currentState.renegotiate
                dispatch(event)
                // 대상이 큐에서 사라져 시트가 스스로 닫혔다 — 답과 같이 횟수를 0 으로 돌린다. 남겨 두면
                // 그 행동이 큐로 돌아온 뒤 한 번만 보내도 4 로 세어 시트가 곧장 다시 뜬다.
                if (openSheet != null && currentState.renegotiate == null) clearSentBackCount(openSheet.actionId)
            }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TodoContract.Intent) {
        when (intent) {
            TodoContract.Intent.Enter -> viewModelScope.launch {
                val loaded = uiState.first { it.home !is TodoHomeUiState.Loading }
                val success = loaded.home as? TodoHomeUiState.Success
                analyticsHelper.logTaskListViewed(
                    visibleCount = success?.totalCount ?: 0,
                    activeCount = success?.active?.size ?: 0,
                    subtaskVisibleCount = success?.subtaskVisibleCount ?: 0,
                    view = loaded.cardState.viewMode.takeIf { success != null },
                )
            }

            is TodoContract.Intent.ToggleDone ->
                onToggleDone(intent.todo)

            TodoContract.Intent.CompleteNow ->
                onCompleteNow()

            TodoContract.Intent.SwapNowNext ->
                onSwapNowNext()

            // 후보가 하나도 없으면 열지 않는다 — 고를 것이 없는 빈 시트를 내보내지 않는다.
            TodoContract.Intent.OpenPickSheet ->
                if (currentState.pickCandidates.isNotEmpty()) {
                    cancelFeedbackCheck()
                    dispatch(TodoContract.Event.PickSheetOpened)
                }

            TodoContract.Intent.ClosePickSheet ->
                dispatch(TodoContract.Event.PickSheetClosed)

            is TodoContract.Intent.SelectPickRow ->
                onSelectPickRow(intent.parentId)

            is TodoContract.Intent.PickNext ->
                onPickNext(intent.actionId)

            is TodoContract.Intent.AnswerRenegotiation ->
                onAnswerRenegotiation(
                    when (intent.choice) {
                        RenegotiationChoice.SPLIT -> RenegotiationAnswer.SPLIT
                        RenegotiationChoice.KEEP -> RenegotiationAnswer.KEEP
                    },
                )

            TodoContract.Intent.CloseRenegotiation ->
                onAnswerRenegotiation(RenegotiationAnswer.DISMISSED)

            is TodoContract.Intent.SetViewMode ->
                onSetViewMode(intent.mode)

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

            is TodoContract.Intent.OpenFromReminder -> {
                cancelFeedbackCheck()
                chatAutoOpenGate.tryConsume()
                viewModelScope.launch {
                    val loaded = uiState.first { it.home !is TodoHomeUiState.Loading }
                    if (loaded.items.any { it.id == intent.id }) {
                        handleIntent(TodoContract.Intent.EditTodo(intent.id))
                    } else {
                        dispatch(TodoContract.Event.SheetsDismissed)
                    }
                }
            }

            TodoContract.Intent.OpenAddSheet -> {
                cancelFeedbackCheck()
                chatAutoOpenGate.tryConsume()
                dispatch(TodoContract.Event.AddSheetOpened)
            }

            TodoContract.Intent.DismissSheets -> {
                cancelFeedbackCheck()
                chatAutoOpenGate.tryConsume()
                dispatch(TodoContract.Event.SheetsDismissed)
            }

            TodoContract.Intent.CloseAddSheet ->
                dispatch(TodoContract.Event.AddSheetClosed)

            is TodoContract.Intent.SubmitNewTodo -> {
                if (addTodoInFlight) return
                addTodoInFlight = true
                viewModelScope.launch {
                    try {
                        val remindAt = intent.remindAt?.atLogicalToday()
                        val added = addTodoUseCase(intent.title, intent.estimatedMinutes, intent.memo, remindAt)
                        if (!added.isReminderRejected) analyticsHelper.logReminderChanged(added.id, isSample = false, before = null, after = remindAt)
                        analyticsHelper.logTaskCreated(
                            taskId = added.id,
                            parentId = null,
                            isSample = false,
                            sizeAtCreation = intent.estimatedMinutes,
                            titleLength = intent.title.trim().length,
                            memoLength = intent.memo.orEmpty().trim().length,
                        )
                        uiState.first { state -> state.items.any { it.id == added.id } }
                        dispatch(TodoContract.Event.AddSheetClosed)
                        if (added.isReminderRejected) {
                            notifyReminderRejected()
                        }
                        // 삽입이 홈 관찰에 반영된 뒤에 묻는다 — 앞에서 부르면 방금 적은 행을 못 본다.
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

            TodoContract.Intent.OpenArchive -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(ArchiveRoute))
            }

            TodoContract.Intent.OpenSettings -> {
                dispatch(TodoContract.Event.MenuClosed)
                setSideEffect(TodoContract.SideEffect.Navigate(SettingsRoute))
            }

            TodoContract.Intent.ConsiderAutoOpenChat -> {
                if (currentState.home !is TodoHomeUiState.Empty) return
                viewModelScope.launch {
                    if (todoRepository.hasTodayTodos()) return@launch
                    // 게이트 소비는 마지막 — 앞 조건이 어긋난 채 소비하면 정작 띄워야 할 때 못 띄운다.
                    // 조회가 도는 사이 홈이 채워졌을 수 있어 홈을 다시 본다.
                    if (currentState.home is TodoHomeUiState.Empty && chatAutoOpenGate.tryConsume()) {
                        setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(source = "auto_empty")))
                    }
                }
            }

            is TodoContract.Intent.ToggleExpand ->
                dispatch(TodoContract.Event.ExpandToggled(intent.id))

            is TodoContract.Intent.ToggleSubtask ->
                onToggleSubtask(intent.subtask)

            TodoContract.Intent.CloseEdit ->
                dispatch(TodoContract.Event.EditClosed)

            is TodoContract.Intent.DraftTitleChanged ->
                updateDraft { it.copy(title = intent.title) }

            is TodoContract.Intent.DraftMemoChanged ->
                updateDraft { it.copy(memo = intent.memo.ifEmpty { null }) }

            is TodoContract.Intent.DraftMinutesChanged ->
                updateDraft { it.copy(estimatedMinutes = intent.minutes) }

            is TodoContract.Intent.DraftReminderChanged ->
                updateDraft { it.copy(remindAt = intent.at?.atLogicalToday()) }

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

            TodoContract.Intent.SplitTodo -> {
                // AI가 붙일 하위작업이 초안을 덮지 않도록 먼저 커밋한다. 편집 시트를 닫는 것도 필수 —
                // 열린 ModalBottomSheet은 자체 window라 챗 오버레이 위를 덮는다.
                val source = if (currentState.edit?.draft?.subtasks?.isNotEmpty() == true) {
                    "detail_split_more"
                } else {
                    "detail_split"
                }
                val isSample = currentState.edit?.origin?.isSample == true
                val id = commitEditAndClose()
                id?.let {
                    val route = if (isSample) ChatRoute(splitIntro = true, source = source) else ChatRoute(itemId = it, source = source)
                    setSideEffect(TodoContract.SideEffect.Navigate(route))
                }
            }

            TodoContract.Intent.StartFocusTimer -> {
                val id = commitEditAndClose()
                id?.let { setSideEffect(TodoContract.SideEffect.Navigate(TimerRoute(taskId = it))) }
            }

            is TodoContract.Intent.SendFeedback -> viewModelScope.launch {
                dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Sending))
                val sent = feedbackRepository.send(intent.text)
                if (sent) {
                    analyticsHelper.logHomeFeedbackSent(
                        textLength = intent.text.trim().take(FeedbackRepository.MAX_INPUT_LENGTH).length,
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
                askFeedbackIfIdle()

            TodoContract.Intent.CloseFeedbackSheet ->
                dispatch(TodoContract.Event.FeedbackStageChanged(null))

            TodoContract.Intent.DeleteFromEdit -> {
                val id = currentState.edit?.origin?.id
                dispatch(TodoContract.Event.EditClosed)
                id?.let { viewModelScope.launch { todoRepository.delete(it) } }
            }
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
                val result = saveTodoEditUseCase(edit.origin, edit.draft)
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
                    notifyReminderRejected()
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

    /**
     * 거부는 아무것도 쓰지 않아 저장된 시각이 곧 이전 값이다 — 되돌릴 초안은 시트와 함께 이미 사라졌다.
     * 안내를 띄우는 자리는 `TodoRoute`가 정한다.
     */
    private fun notifyReminderRejected() {
        setSideEffect(TodoContract.SideEffect.ShowMessage(uiText(R.string.todo_snackbar_reminder_past)))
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

    /**
     * 카드 뷰의 완료. 목록 뷰의 유예를 타지 않는 것은 완료 버튼에 체크 원이 없어 재탭이 취소가
     * 되면 "완료를 두 번 눌렀더니 되돌아간다"가 되기 때문이다.
     *
     * 순서는 ① 커밋 대기 표시 ② 덮어쓰기 값 ③ Room 이다. ②가 ③보다 앞인 이유는 Room 방출이 먼저
     * 오면 저장된 지금 id 가 완료된 행을 가리켜 한 프레임 동안 파생 값으로 튀기 때문이다.
     */
    private fun onCompleteNow() {
        val now = currentState.card?.now ?: return
        val next = currentState.card?.next
        val restored = currentState.cardState
        viewModelScope.launch {
            dispatch(TodoContract.Event.CompletionStarted(now.id))
            todoRepository.setNowNext(
                nowActionId = next?.id,
                nextActionId = null,
                nextOrigin = null,
            )
            // 스냅샷은 쓰기 전에 뜬다 — Room 재방출이 먼저 도착하면 완료된 행에서 읽어 from 이 done 이 된다.
            val logCompleted = statusChangedLogger(now.id, from = TaskStatus.ACTIVE, to = TaskStatus.DONE, source = TaskStatusSource.CARD)
            val written = runCatchingCancellable { completeAction(now.id, now.todoId) }
            // 목록 체크와 달리 이 경로에는 실패 롤백이 있다. 쓰기 앞에서 찍으면 되돌린 완료가
            // 카드 완료 코호트에 남는다.
            if (written.isSuccess) {
                logCompleted()
            } else {
                // 되돌리지 않으면 완료되지 않은 행동이 다음 자리로 밀린 채 남는다.
                dispatch(TodoContract.Event.CompletionCancelled(now.id))
                todoRepository.setNowNext(
                    nowActionId = restored.nowActionId,
                    nextActionId = restored.nextActionId,
                    nextOrigin = restored.nextOrigin,
                )
                setSideEffect(
                    TodoContract.SideEffect.ShowMessage(uiText(R.string.todo_snackbar_complete_failed)),
                )
            }
        }
    }

    /**
     * 행동이 부모 자신이면 부모 행을, 하위 작업이면 그 하위 행을 쓴다. 마지막 하위를 끝내 부모까지
     * 완료되면 부모의 완료 이벤트도 찍는다 — 스냅샷은 쓰기 전에 떠야 전이 전 값이 실린다.
     */
    private suspend fun completeAction(actionId: String, todoId: String) {
        if (actionId == todoId) {
            val todo = currentState.items.firstOrNull { it.id == actionId } ?: return
            toggleTodoUseCase(todo)
        } else {
            // 카드에서 끝낸 마지막 하위로 완료된 부모도 카드 완료 코호트에 든다.
            val logParentCompleted = statusChangedLogger(
                todoId,
                from = TaskStatus.ACTIVE,
                to = TaskStatus.DONE,
                source = TaskStatusSource.CARD,
            )
            if (toggleTodoUseCase(actionId, currentlyDone = false) != null) logParentCompleted()
        }
    }

    /**
     * 다음이 있을 때만 받는다 — 맞바꿀 상대가 없으면 뒷 카드도 없다.
     *
     * 맞바꿈과 그 행동의 횟수 +1 은 한 번의 쓰기다. 횟수가 [RENEGOTIATE_AT] 에 닿는 그 탭에서 시트를
     * 여는데, 시트는 맞바꿈이 끝난 뒤에 뜬다 — 맞바꿈을 보류하고 답을 기다리면 시트를 닫았을 때 탭이
     * 없던 일이 된다. 큐에 없는 id 의 항목(완료·보관·삭제)은 이 쓰기에서 지운다.
     */
    private fun onSwapNowNext() {
        val card = currentState.card ?: return
        val now = card.now ?: return
        val next = card.next ?: return
        val stored = prunedSentBackCounts()
        val count = (stored[now.id] ?: 0) + 1
        val counts = stored + (now.id to count)
        viewModelScope.launch {
            todoRepository.setNowNext(
                nowActionId = next.id,
                nextActionId = now.id,
                nextOrigin = NextOrigin.SENT_BACK,
                sentBackCounts = counts,
            )
            analyticsHelper.logNowCardSwapped(
                taskId = now.id,
                parentId = now.parentIdOrNull(),
                isSample = isSampleTodo(now.todoId),
                sentBackCount = count,
            )
            if (count >= RENEGOTIATE_AT) {
                cancelFeedbackCheck()
                dispatch(
                    TodoContract.Event.RenegotiationOpened(
                        RenegotiateSheetUiState(actionId = now.id, todoId = now.todoId),
                    ),
                )
            }
        }
    }

    /**
     * 어느 답이든 그 행동의 횟수를 0 으로 돌린다(항목을 지운다). 쪼개기는 chat 을 열고, 뒤로 보내기와
     * 닫기는 아무것도 되돌리지 않는다 — 맞바꿈은 시트가 뜨기 전에 끝나 있다.
     */
    private fun onAnswerRenegotiation(answer: RenegotiationAnswer) {
        val sheet = currentState.renegotiate ?: return
        dispatch(TodoContract.Event.RenegotiationClosed)
        analyticsHelper.logNowCardRenegotiated(
            taskId = sheet.actionId,
            parentId = sheet.todoId.takeIf { it != sheet.actionId },
            isSample = isSampleTodo(sheet.todoId),
            answer = answer,
        )
        clearSentBackCount(sheet.actionId)
        if (answer == RenegotiationAnswer.SPLIT) {
            setSideEffect(TodoContract.SideEffect.Navigate(ChatRoute(itemId = sheet.todoId)))
        }
    }

    /** 그 행동의 횟수를 0 으로 돌린다(항목을 지운다). 지금·다음은 건드리지 않는다. */
    private fun clearSentBackCount(actionId: String) {
        pendingSentBackClears += actionId
        val counts = prunedSentBackCounts()
        viewModelScope.launch { todoRepository.setSentBackCounts(counts) }
    }

    /**
     * 저장된 횟수 맵에서 답을 기다리는 항목과 큐에 없는 id(완료·보관·삭제)를 뺀 것. 횟수를 쓰는 두
     * 자리(교환·답)가 같은 프룬을 타야 "큐에 없는 항목은 다음 쓰기에서 지운다"가 한 규칙으로 남는다.
     */
    private fun prunedSentBackCounts(): Map<String, Int> {
        val queueIds = (currentState.home as? TodoHomeUiState.Success)?.actionQueue()?.map { it.id }.orEmpty()
        return (currentState.cardState.sentBackCounts - pendingSentBackClears).filterKeys { it in queueIds }
    }

    /**
     * 같은 값이면 쓰지도 찍지도 않는다 — 이미 선택된 칸을 다시 누른 것은 전환이 아니다. 저장된 값으로
     * 시작할 때 찍지 않는 것은 이 함수가 Intent 에서만 불리기 때문이다.
     */
    private fun onSetViewMode(mode: HomeViewMode) {
        if ((requestedViewMode ?: currentState.cardState.viewMode) == mode) return
        requestedViewMode = mode
        viewModelScope.launch {
            todoRepository.setViewMode(mode)
            analyticsHelper.logHomeViewChanged(to = mode)
        }
    }

    /**
     * 세트 행이면 펼치고, 단독 행이면 고른 것으로 둔다. 후보에 없는 행은 받지 않고, 시트가 닫힌 뒤
     * 도착한 탭('다음으로'와 거의 동시에 누른 행)도 받지 않는다 — 받으면 닫힌 시트가 되살아난다.
     */
    private fun onSelectPickRow(parentId: String) {
        if (currentState.pick == null) return
        val candidate = currentState.pickCandidates.firstOrNull { it.parentId == parentId } ?: return
        val isSet = candidate is PickCandidateUiState.Set
        dispatch(
            TodoContract.Event.PickRowSelected(
                setId = parentId.takeIf { isSet },
                singleId = parentId.takeUnless { isSet },
            ),
        )
    }

    /**
     * 다음 자리 하나만 덮어쓴다. 지금은 **저장된 값 그대로** 다시 쓴다 — 화면이 파생으로 들고 있던
     * 지금을 여기서 적으면 고르기가 지금까지 고정해 버린다.
     */
    private fun onPickNext(actionId: String) {
        val picked = currentState.pickCandidates.firstOrNull { it.actionId == actionId }
        dispatch(TodoContract.Event.PickSheetClosed)
        if (currentState.card?.now?.id == actionId) return
        val storedNow = currentState.cardState.nowActionId
        viewModelScope.launch {
            todoRepository.setNowNext(
                nowActionId = storedNow,
                nextActionId = actionId,
                nextOrigin = NextOrigin.PICKED,
            )
            if (picked != null) {
                analyticsHelper.logNextPicked(
                    taskId = actionId,
                    parentId = picked.parentId,
                    isSample = isSampleTodo(picked.parentId),
                    kind = if (picked is PickCandidateUiState.Set) PickedKind.SET else PickedKind.SINGLE,
                )
            }
        }
    }

    private fun ActionUiState.parentIdOrNull(): String? = todoId.takeIf { it != id }

    /** 홈 스냅샷에 없으면 false — 계측 기본값이지 비샘플 단정이 아니다. */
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
                if (toggleTodoUseCase(subtask.id, currentlyDone = false) != null) logParentCompleted()
            }
        }
    }

    /**
     * 전이 전 스냅샷을 잡고 쓰기 성공 후 기록한다. 취소·실패는 완료로 세지 않으며
     * Room 재방출이 완료 수나 이전 상태를 사후값으로 바꾸지 못한다.
     *
     * @param from 스냅샷에 없는 행(보관 등)일 때만 쓰이는 폴백 — 목록에 있으면 그 행의 실제 상태가 이긴다.
     */
    private suspend fun commitStatusChange(
        id: String,
        from: TaskStatus,
        to: TaskStatus,
        source: TaskStatusSource? = null,
        commit: suspend () -> Unit,
    ) {
        val logStatusChanged = statusChangedLogger(id, from, to, source)
        commit()
        logStatusChanged()
    }

    /**
     * 스냅샷은 지금 뜨고 전송은 돌려준 람다가 한다 — 쓰기가 성공한 뒤에만 찍어야 하는 경로(카드 완료,
     * 하위 완료로 함께 완료된 부모)가 전이 전 값을 실을 수 있게.
     *
     * @param from 스냅샷에 없는 행(보관 등)일 때만 쓰이는 폴백 — 목록에 있으면 그 행의 실제 상태가 이긴다.
     */
    private fun statusChangedLogger(
        id: String,
        from: TaskStatus,
        to: TaskStatus,
        source: TaskStatusSource? = null,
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
                source = source,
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
            is TodoContract.Event.HomeLoaded -> {
                // 방출마다 Success를 새로 만들므로 사용자 상호작용 값은 이전 Success에서 이어받는다.
                val previous = state.home as? TodoHomeUiState.Success
                val loaded = state.copy(
                    home = event.todos.toUiState(
                        collapsedIds = previous?.collapsedIds.orEmpty(),
                        // 커밋 관찰 = 이 교집합 프룬(그 방출이 곧 커밋). 사라진 행의 id도 함께 떨어진다.
                        completingIds = previous?.completingIds.orEmpty().intersect(event.todos.incompleteIds()),
                    ),
                    cardState = event.cardState,
                    // 대상이 목록에서 사라지면(삭제/보관) 시트도 접는다. 완료 행도 찾는 범위다 — 활성만 보면 시트 안에서
                    // 완료한 할 일이 시트를 스스로 닫는다. 스냅샷·초안은 갱신하지 않는다 — 재방출이 편집 중인 값을 덮는다.
                    edit = state.edit?.takeIf { edit -> event.todos.any { it.id == edit.origin.id } },
                )
                // 고르기 시트는 이 방출의 후보를 그대로 따른다. 펼쳤던 세트가 후보에서 빠지면 펼침만 풀고,
                // 후보가 하나도 남지 않으면 시트를 닫는다 — 열 때 후보 0이면 열지 않는 것과 같은 규칙이다.
                val candidates = loaded.pickCandidates
                loaded.copy(
                    pick = state.pick?.takeIf { candidates.isNotEmpty() }?.retainIn(candidates),
                    // 재협상 대상이 큐에서 사라지면(완료·보관·삭제) 시트를 닫는다 — 없는 행을 쪼개지 않는다.
                    renegotiate = state.renegotiate?.takeIf { sheet ->
                        (loaded.home as? TodoHomeUiState.Success)?.actionQueue()?.any { it.id == sheet.actionId } == true
                    },
                )
            }

            is TodoContract.Event.CompletionStarted ->
                state.updateSuccess { it.copy(completingIds = it.completingIds + event.id) }

            TodoContract.Event.PickSheetOpened ->
                state.copy(pick = PickSheetUiState())

            TodoContract.Event.PickSheetClosed ->
                state.copy(pick = null)

            is TodoContract.Event.PickRowSelected ->
                state.copy(pick = PickSheetUiState(event.setId, event.singleId))

            is TodoContract.Event.RenegotiationOpened ->
                state.copy(renegotiate = event.sheet)

            TodoContract.Event.RenegotiationClosed ->
                state.copy(renegotiate = null)

            is TodoContract.Event.CompletionCancelled ->
                state.updateSuccess { it.copy(completingIds = it.completingIds - event.id) }

            TodoContract.Event.AddSheetOpened -> state.copy(
                isAddSheetVisible = true,
                isMenuVisible = false,
                edit = null,
                feedbackStage = null,
            )
            TodoContract.Event.AddSheetClosed -> state.copy(isAddSheetVisible = false)
            TodoContract.Event.SheetsDismissed -> state.copy(
                isAddSheetVisible = false,
                isMenuVisible = false,
                edit = null,
                feedbackStage = null,
            )

            TodoContract.Event.MenuOpened -> state.copy(isMenuVisible = true)
            TodoContract.Event.MenuClosed -> state.copy(isMenuVisible = false)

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
                // 알림 탭 진입은 고르기 시트가 열린 채 올 수 있다 — 시트 둘을 겹치지 않는다.
                state.copy(
                    isAddSheetVisible = false,
                    isMenuVisible = false,
                    edit = origin?.let { EditSheetUiState(origin = it, draft = it) },
                    feedbackStage = null,
                    pick = null,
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
        }

    /**
     * 다른 시트·메뉴가 떠 있으면 청하지 않는다 — 시트 둘이 겹치고, 그 상태로 마커를 박으면 보지도
     * 못한 요청이 소진된다. 알림 탭으로 상세 시트가 열린 진입이 그 자리다.
     */
    /**
     * 유휴 판정은 판정 **뒤에** 한 번 더 한다 — [checkFeedbackDueUseCase] 가 중단된 사이 사용자가 연
     * 시트 위로 피드백 시트가 겹쳐 뜨면, 그것을 닫아야 원래 시트가 다시 보인다.
     */
    private fun askFeedbackIfIdle() {
        if (!isFeedbackSurfaceIdle()) return
        feedbackCheckJob?.cancel()
        feedbackCheckJob = viewModelScope.launch {
            if (checkFeedbackDueUseCase() && isFeedbackSurfaceIdle()) {
                dispatch(TodoContract.Event.FeedbackStageChanged(FeedbackStageUiState.Ask))
            }
        }
    }

    private fun cancelFeedbackCheck() {
        feedbackCheckJob?.cancel()
        feedbackCheckJob = null
    }

    private fun isFeedbackSurfaceIdle(): Boolean {
        val state = currentState
        return state.feedbackStage == null && !state.isAddSheetVisible && !state.isMenuVisible &&
            state.edit == null && state.pick == null && state.renegotiate == null
    }

    private fun TodoContract.State.updateSuccess(
        transform: (TodoHomeUiState.Success) -> TodoHomeUiState.Success,
    ): TodoContract.State =
        (home as? TodoHomeUiState.Success)?.let { copy(home = transform(it)) } ?: this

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

        /** 같은 행동을 그날 이만큼 뒤로 보내면 재협상을 묻는다. 설정으로 바꾸지 않는다. */
        const val RENEGOTIATE_AT = 3
    }
}
