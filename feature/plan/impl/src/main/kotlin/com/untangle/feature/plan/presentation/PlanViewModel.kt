package com.untangle.feature.plan.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.plan.data.repository.PlanEngagementRepository
import com.untangle.core.common.ui.uiText
import com.untangle.feature.plan.R
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.domain.model.DroppedAtWrite
import com.untangle.feature.plan.domain.model.EstimatedMinutesWrite
import com.untangle.feature.plan.domain.model.PlanCalendarEvent
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException
import com.untangle.feature.plan.domain.model.PlacedPlanTask
import com.untangle.feature.plan.domain.model.PlanDeletion
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.model.PlanTaskSchedule
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.domain.model.ReminderMove
import com.untangle.feature.plan.domain.repository.EventRepository
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.domain.usecase.SavePlanEditUseCase
import com.untangle.feature.plan.logPlanEntry
import com.untangle.feature.plan.logPlanReminderChanged
import com.untangle.feature.plan.logPlanSubtaskCreated
import com.untangle.feature.plan.logPlanTaskCreated
import com.untangle.feature.plan.logPlanTaskDetailViewed
import com.untangle.feature.plan.logPlanTaskEdited
import com.untangle.feature.plan.logPlanTaskStatusChanged
import com.untangle.feature.plan.logPlanTodoEditOpened
import com.untangle.feature.plan.logPlanViewChanged
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.contract.minutes
import com.untangle.feature.plan.presentation.contract.elapsedDuration
import com.untangle.feature.plan.presentation.contract.moveStart
import com.untangle.feature.plan.presentation.contract.placement
import com.untangle.feature.plan.presentation.contract.withPlacement
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
import com.untangle.feature.plan.presentation.contract.state.PlanEditUiState
import com.untangle.feature.plan.presentation.util.DEFAULT_BLOCK_MINUTES
import com.untangle.feature.plan.presentation.util.blockMinutes
import com.untangle.feature.plan.presentation.util.weekOf
import com.untangle.feature.plan.presentation.util.updateSchedule
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val KEY_LAST_REQUEST_ID = "plan.lastRequestId"

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PlanViewModel @Inject constructor(
    private val planRepository: PlanRepository,
    private val eventRepository: EventRepository,
    private val engagementRepository: PlanEngagementRepository,
    private val savePlanEditUseCase: SavePlanEditUseCase,
    private val analyticsHelper: AnalyticsHelper,
    private val crashReporter: CrashReporter,
    private val savedStateHandle: SavedStateHandle,
) : BaseViewModel<PlanContract.State, PlanContract.Intent, PlanContract.Event, PlanContract.SideEffect>(
    PlanContract.State(today = logicalToday()),
) {

    private val requestedDay = MutableStateFlow(currentState.selectedDay)
    private var openJob: Job? = null
    private var addInFlight = false
    private var todayViewPending = false
    private var actionSeq = 0L
    private var lastAction: LastAction? = null
    private val subtaskCompletionJobs = mutableMapOf<String, Job>()
    private val taskCompletionJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            requestedDay
                .flatMapLatest { day ->
                    combine(planRepository.observeDay(day), eventRepository.observeEvents(day)) { tasks, events ->
                        PlanContract.Event.DayLoaded(day, tasks, events)
                    }
                }
                .collect {
                    dispatch(it)
                    recordTodayViewedIfPending()
                }
        }
        viewModelScope.launch {
            uiState
                .map { weekOf(it.selectedDay).first() }
                .distinctUntilChanged()
                .flatMapLatest { monday ->
                    val from = monday.minusWeeks(1)
                    val to = monday.plusDays(13)
                    combine(planRepository.observeDaysWithTasks(from, to), eventRepository.observeDaysWithEvents(from, to)) { tasks, events ->
                        PlanContract.Event.DatesWithPlansLoaded(tasks + events)
                    }
                }
                .collect { dispatch(it) }
        }
        viewModelScope.launch {
            combine(
                planRepository.observeViewMode(),
                planRepository.observeCollapsedListSections(),
                planRepository.observeExpandedTaskIds(),
                PlanContract.Event::PreferencesLoaded,
            ).collect { dispatch(it) }
        }
        // 시트 열림은 State가 쥐므로 바뀐 값만 신호로 옮긴다.
        uiState
            .map { it.add != null || it.edit != null }
            .distinctUntilChanged()
            .onEach { engagementRepository.setEditing(it) }
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        // viewModelScope는 이미 닫혔다.
        CoroutineScope(Dispatchers.IO).launch { engagementRepository.setEditing(false) }
        super.onCleared()
    }

    override fun handleIntent(intent: PlanContract.Intent) {
        if (currentState.selectedIds != null && intent.isIgnoredInSelection()) return
        when (intent) {
            PlanContract.Intent.Resumed -> {
                dispatch(PlanContract.Event.TodayRefreshed(logicalToday()))
                todayViewPending = true
                recordTodayViewedIfPending()
            }
            // 첫 로드를 기다리다 화면을 떠나면 보지 않은 목록이다.
            PlanContract.Intent.Paused -> todayViewPending = false
            is PlanContract.Intent.SelectDay -> selectDay(intent.day)
            is PlanContract.Intent.ShowWeek -> showWeek(intent.monday)
            is PlanContract.Intent.ToggleDone -> toggleDone(intent.taskId)
            is PlanContract.Intent.DropTask -> dropTask(intent.taskId, intent.startTime)
            is PlanContract.Intent.ResizeTask -> resizeTask(intent.taskId, intent.startTime, intent.minutes)
            is PlanContract.Intent.DropEvent -> dropEvent(intent.key, intent.startTime)
            is PlanContract.Intent.ResizeEvent -> resizeEvent(intent.key, intent.startTime, intent.minutes)
            PlanContract.Intent.PressReadOnlyEvent ->
                setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_event_read_only)))
            is PlanContract.Intent.MoveTasks -> {
                endSelection()
                moveTasks(intent.taskIds, intent.day, intent.startTime, intent.remindBeforeMinutes)
            }
            is PlanContract.Intent.DeleteTasks -> {
                endSelection()
                deleteTasks(intent.taskIds)
            }
            PlanContract.Intent.StartSelection -> {
                openJob?.cancel()
                // 남기면 선택 중에 실행 취소가 보이지 않는 카드의 값을 되돌린다.
                discardUndo()
                dispatch(PlanContract.Event.SelectionStarted)
            }
            PlanContract.Intent.EndSelection -> endSelection()
            is PlanContract.Intent.ToggleSelected -> {
                val selected = currentState.selectedIds ?: return
                if (currentState.selectableTasks.none { it.id == intent.taskId }) return
                dispatch(
                    PlanContract.Event.SelectionChanged(
                        if (intent.taskId in selected) selected - intent.taskId else selected + intent.taskId,
                    ),
                )
            }
            PlanContract.Intent.ToggleSelectAll -> {
                val selected = currentState.selectedIds ?: return
                val selectable = currentState.selectableTasks.mapTo(mutableSetOf()) { it.id }
                dispatch(PlanContract.Event.SelectionChanged(if (selected.containsAll(selectable)) emptySet() else selectable))
            }
            PlanContract.Intent.OpenSelectionDateSheet ->
                if (!currentState.selectedIds.isNullOrEmpty()) dispatch(PlanContract.Event.SelectionDateSheetChanged(true))
            PlanContract.Intent.CloseSelectionDateSheet -> dispatch(PlanContract.Event.SelectionDateSheetChanged(false))
            PlanContract.Intent.SendSelectedToChat -> {
                val ids = currentState.selectionChatIds
                if (ids.isEmpty()) return
                endSelection()
                setSideEffect(PlanContract.SideEffect.NavigateToChat.AttachTasks(ids.take(CHAT_TASK_LIMIT), source = "plan_select"))
            }
            is PlanContract.Intent.Undo -> undo(intent.actionId)
            is PlanContract.Intent.SaveScroll -> dispatch(PlanContract.Event.ScrollSaved(intent.day, intent.px))
            PlanContract.Intent.NavigateToNotice -> setSideEffect(PlanContract.SideEffect.NavigateToNotice)
            PlanContract.Intent.NavigateToSettings -> setSideEffect(PlanContract.SideEffect.NavigateToSettings)
            PlanContract.Intent.OpenAdd -> openAdd()
            PlanContract.Intent.OpenToday -> openToday()
            PlanContract.Intent.OpenAddToday -> {
                openToday()
                openAdd()
            }
            PlanContract.Intent.CloseAdd -> dispatch(PlanContract.Event.AddClosed)
            is PlanContract.Intent.ChangeAddMinutes -> dispatch(PlanContract.Event.AddMinutesChanged(intent.minutes))
            is PlanContract.Intent.SubmitAdd -> submitAdd(intent.title, intent.memo)
            is PlanContract.Intent.ConfirmAddSchedule ->
                dispatch(PlanContract.Event.AddScheduleChanged(intent.day, intent.startTime, intent.remindBeforeMinutes))
            PlanContract.Intent.ToggleAnytime -> dispatch(PlanContract.Event.AnytimeToggled)
            is PlanContract.Intent.ChangeViewMode -> changeViewMode(intent.mode, intent.isDragging)
            is PlanContract.Intent.ToggleListSection -> toggleListSection(intent.section)
            is PlanContract.Intent.ToggleTaskExpanded -> toggleTaskExpanded(intent.taskId)
            // 화면은 놓은 순서를 들고 기다리고, 상태는 Room 재방출로만 바뀐다.
            is PlanContract.Intent.ReorderAnytime ->
                viewModelScope.launch {
                    runCatchingCancellable { planRepository.reorder(intent.taskIds) }
                        .onFailure { crashReporter.recordException(it) }
                }
            is PlanContract.Intent.CheckSubtask -> checkSubtask(intent.taskId, intent.subtaskId)
            is PlanContract.Intent.OpenTask -> openTask(intent.id)
            is PlanContract.Intent.OpenEvent -> currentState.events.firstOrNull { it.key == intent.key }
                ?.takeUnless { it.isRetained }
                ?.let { dispatch(PlanContract.Event.EventSheetChanged(it.key)) }
            PlanContract.Intent.CloseEvent -> dispatch(PlanContract.Event.EventSheetChanged(null))
            PlanContract.Intent.OpenEventInCalendar -> currentState.openEvent?.let {
                val ref = currentState.writtenEventRefs[it.occurrenceKey] ?: it.ref
                setSideEffect(PlanContract.SideEffect.OpenCalendarEvent(ref.eventId, it.beginMillis, it.endMillis))
            }

            is PlanContract.Intent.DraftTitleChanged ->
                updateDraft { it.copy(title = intent.title) }

            is PlanContract.Intent.DraftMemoChanged ->
                updateDraft { it.copy(memo = intent.memo.ifEmpty { null }) }

            is PlanContract.Intent.DraftMinutesChanged ->
                updateDraft { it.copy(estimatedMinutes = intent.minutes) }

            is PlanContract.Intent.DraftScheduleChanged ->
                updateDraft { draft ->
                    draft.updateSchedule { it.withSchedule(intent.day, intent.startTime, intent.remindBeforeMinutes) }
                }

            is PlanContract.Intent.DraftReminderBeforeChanged ->
                updateDraft { draft -> draft.updateSchedule { it.withReminderBefore(intent.minutes) } }

            PlanContract.Intent.DraftToggleDone ->
                updateDraft { it.copy(isDone = !it.isDone) }

            is PlanContract.Intent.DraftAddSubtask -> {
                val title = intent.title.trim()
                if (title.isNotEmpty()) {
                    // id는 저장 전까지 목록 키로만 쓰는 임시 값이다 — 저장할 때 Repository가 새 id를 발급한다.
                    val row = PlanSubtask(id = UUID.randomUUID().toString(), title = title, isDone = false, estimatedMinutes = null)
                    updateDraft { it.copy(subtasks = it.subtasks + row) }
                }
            }

            is PlanContract.Intent.DraftUpdateSubtaskTitle ->
                updateDraft { draft -> draft.mapSubtask(intent.id) { it.copy(title = intent.title) } }

            is PlanContract.Intent.DraftToggleSubtask ->
                updateDraft { draft -> draft.mapSubtask(intent.id) { it.copy(isDone = !it.isDone) } }

            is PlanContract.Intent.DraftDeleteSubtask ->
                updateDraft { draft -> draft.copy(subtasks = draft.subtasks.filterNot { it.id == intent.id }) }

            is PlanContract.Intent.DraftReorderSubtasks ->
                updateDraft { draft -> draft.copy(subtasks = draft.subtasks.sortedBy { intent.ids.indexOf(it.id) }) }

            PlanContract.Intent.SaveEdit -> commitEditAndClose()

            PlanContract.Intent.RequestCloseEdit ->
                if (currentState.edit?.isDirty == true) {
                    dispatch(PlanContract.Event.DiscardPromptOpened)
                } else {
                    closeEdit()
                }

            PlanContract.Intent.ConfirmDiscard, PlanContract.Intent.CloseEdit -> closeEdit()

            PlanContract.Intent.DismissDiscardPrompt -> dispatch(PlanContract.Event.DiscardPromptClosed)

            // 샘플은 서버에 없어 AI가 쪼갤 수 없다 — 시트도 버튼을 그리지 않는다.
            PlanContract.Intent.SplitTask -> if (currentState.edit?.origin?.isSample == false) {
                commitEditAndClose { edit ->
                    // 챗 진입 source는 todo의 상세와 같은 값이다.
                    val source = if (edit.draft.subtasks.isNotEmpty()) "detail_split_more" else "detail_split"
                    setSideEffect(PlanContract.SideEffect.NavigateToChat.SplitTask(taskId = edit.origin.id, source = source))
                }
            }

            PlanContract.Intent.StartFocusTimer -> commitEditAndClose { edit ->
                setSideEffect(PlanContract.SideEffect.NavigateToTimer(taskId = edit.origin.id))
            }

            PlanContract.Intent.DeleteFromEdit -> {
                val id = currentState.edit?.origin?.id
                closeEdit()
                id?.let {
                    viewModelScope.launch {
                        withContext(NonCancellable) {
                            if (planRepository.getTaskDetail(it) != null) planRepository.delete(it)
                        }
                    }
                }
            }
        }
    }

    fun onExternalRequest(request: PlanRequest) {
        if (savedStateHandle.get<String>(KEY_LAST_REQUEST_ID) == request.id) return
        val markHandled = { savedStateHandle[KEY_LAST_REQUEST_ID] = request.id }
        endSelection()
        dispatch(PlanContract.Event.EventSheetChanged(null))
        when (request) {
            is PlanRequest.ShowToday -> {
                handleIntent(PlanContract.Intent.OpenToday)
                markHandled()
                analyticsHelper.logPlanEntry(request)
            }
            is PlanRequest.AddToday -> {
                handleIntent(PlanContract.Intent.OpenAddToday)
                markHandled()
                analyticsHelper.logPlanEntry(request)
            }
            // 읽는 중에 프로세스가 종료되면 복원 때 다시 처리하도록 읽기가 끝난 뒤 기록한다.
            is PlanRequest.OpenTask ->
                openTask(request.taskId, fromReminder = true, entry = request, onRead = markHandled)
            is PlanRequest.ShowDay -> {
                openDay(LocalDate.parse(request.date))
                markHandled()
                analyticsHelper.logPlanEntry(request)
            }
        }
    }

    override fun reduce(state: PlanContract.State, event: PlanContract.Event): PlanContract.State =
        when (event) {
            is PlanContract.Event.DayLoaded -> {
                val pending = state.stillPending(event)
                state.copy(
                    day = event.day,
                    tasks = event.tasks,
                    events = event.events,
                    openEventKey = state.openEvent?.let { opened ->
                        event.events.firstOrNull { it.occurrenceKey == opened.occurrenceKey }?.key
                    },
                    isDayLoaded = true,
                    pendingStarts = pending,
                    pendingDroppedAt = state.pendingDroppedAt.filterKeys(pending::containsKey),
                    pendingResizes = state.stillResizing(event),
                    pendingEvents = state.stillPlacingEvents(event),
                    writtenEventRefs = state.writtenEventRefs.filterNot { (key, ref) ->
                        event.events.any { it.occurrenceKey == key && it.ref == ref }
                    },
                    // 쓰기가 남긴 방출에서 완료된 행은 빠진다. 그 방출이 곧 커밋이다.
                    completingSubtaskIds = state.completingSubtaskIds.intersect(
                        event.tasks.remainingSubtaskIds() + state.subtaskCompletionHolds,
                    ),
                    completingTaskIds = state.completingTaskIds.intersect(
                        event.tasks.remainingTaskIds() + state.taskCompletionHolds,
                    ),
                ).pruneSelection()
            }
            is PlanContract.Event.EventSheetChanged -> state.copy(openEventKey = event.key)
            is PlanContract.Event.DaySelected -> state.copy(selectedDay = event.day, savedScroll = null)
            is PlanContract.Event.TodayRefreshed -> state.copy(today = event.today)
            is PlanContract.Event.DatesWithPlansLoaded -> state.copy(datesWithPlans = event.dates)
            is PlanContract.Event.ScrollSaved -> state.copy(savedScroll = PlanContract.SavedScroll(event.day, event.px))
            is PlanContract.Event.AddOpened -> state.copy(add = event.add)
            PlanContract.Event.AddClosed -> state.copy(add = null, addSheetKey = state.addSheetKey + 1)
            is PlanContract.Event.AddMinutesChanged -> state.copy(add = state.add?.copy(estimatedMinutes = event.minutes))
            is PlanContract.Event.AddScheduleChanged ->
                state.copy(
                    add = state.add?.copy(
                        day = event.day,
                        startTime = event.startTime,
                        remindBeforeMinutes = event.remindBeforeMinutes,
                    ),
                )
            PlanContract.Event.AnytimeToggled -> state.copy(anytimeCollapsed = !state.anytimeCollapsed)
            is PlanContract.Event.PreferencesLoaded ->
                state.copy(viewMode = event.mode, collapsedListSections = event.sections, expandedTaskIds = event.taskIds)
                    .pruneSelection()
            is PlanContract.Event.SubtaskCompletionStarted ->
                state.copy(
                    completingSubtaskIds = state.completingSubtaskIds + event.subtaskId,
                    subtaskCompletionHolds = state.subtaskCompletionHolds + event.subtaskId,
                )
            is PlanContract.Event.SubtaskCompletionHoldEnded ->
                state.copy(subtaskCompletionHolds = state.subtaskCompletionHolds - event.subtaskId)
            is PlanContract.Event.SubtaskCompletionCancelled ->
                state.copy(
                    completingSubtaskIds = state.completingSubtaskIds - event.subtaskId,
                    subtaskCompletionHolds = state.subtaskCompletionHolds - event.subtaskId,
                )
            is PlanContract.Event.TaskCompletionStarted ->
                state.copy(
                    completingTaskIds = state.completingTaskIds + event.taskId,
                    taskCompletionHolds = state.taskCompletionHolds + event.taskId,
                )
            is PlanContract.Event.TaskCompletionHoldEnded ->
                state.copy(taskCompletionHolds = state.taskCompletionHolds - event.taskId)
            is PlanContract.Event.TaskCompletionCancelled ->
                state.copy(
                    completingTaskIds = state.completingTaskIds - event.taskId,
                    taskCompletionHolds = state.taskCompletionHolds - event.taskId,
                )
            // 놓기와 조절은 같은 할 일의 앞선 대기 값을 서로 지운다 — 남은 값이 뒤따른 쓰기를 덮지 않게.
            is PlanContract.Event.TaskDropped ->
                state.copy(
                    pendingStarts = state.pendingStarts + (event.taskId to event.startTime),
                    pendingDroppedAt = state.pendingDroppedAt + (event.taskId to event.droppedAt),
                    pendingResizes = state.pendingResizes - event.taskId,
                )
            // 대기 값이 그 놓기의 값일 때만 지워, 같은 할 일을 다른 시각으로 다시 놓았으면 뒤의 놓기를 남긴다.
            is PlanContract.Event.DropReverted ->
                if (state.pendingStarts.containsKey(event.taskId) && state.pendingStarts[event.taskId] == event.startTime) {
                    state.copy(pendingStarts = state.pendingStarts - event.taskId)
                } else {
                    state
                }
            is PlanContract.Event.TaskResized ->
                state.copy(
                    pendingStarts = state.pendingStarts - event.taskId,
                    pendingResizes = state.pendingResizes + (event.taskId to event.resize),
                )
            is PlanContract.Event.ResizeReverted ->
                if (state.pendingResizes[event.taskId] == event.resize) {
                    state.copy(pendingResizes = state.pendingResizes - event.taskId)
                } else {
                    state
                }
            is PlanContract.Event.EventPlaced -> state.copy(pendingEvents = state.pendingEvents + (event.key to event.placed))
            is PlanContract.Event.EventPlacementReverted ->
                if (state.pendingEvents[event.key] == event.placed) {
                    state.copy(
                        pendingEvents = event.previous
                            ?.takeUnless { previous -> state.events.any { it.occurrenceKey == event.key && it.placement == previous } }
                            ?.let { state.pendingEvents + (event.key to it) } ?: (state.pendingEvents - event.key),
                    )
                } else {
                    state
                }
            is PlanContract.Event.EventWritten ->
                if (state.events.any { it.occurrenceKey == event.key && it.ref == event.ref }) state
                else state.copy(writtenEventRefs = state.writtenEventRefs + (event.key to event.ref))
            is PlanContract.Event.EventWriting -> state.copy(
                writingEventKeys = if (event.isWriting) state.writingEventKeys + event.key else state.writingEventKeys - event.key,
            )
            is PlanContract.Event.PendingPlacementsCleared ->
                state.copy(pendingStarts = state.pendingStarts - event.taskIds, pendingResizes = state.pendingResizes - event.taskIds)
            is PlanContract.Event.EditOpened -> state.copy(edit = event.edit)
            PlanContract.Event.EditClosed -> state.copy(edit = null)
            is PlanContract.Event.DraftChanged -> state.copy(edit = state.edit?.copy(draft = event.draft))
            PlanContract.Event.DiscardPromptOpened -> state.copy(edit = state.edit?.copy(isDiscardDialogVisible = true))
            PlanContract.Event.DiscardPromptClosed -> state.copy(edit = state.edit?.copy(isDiscardDialogVisible = false))
            PlanContract.Event.SelectionStarted -> state.copy(selectedIds = emptySet())
            PlanContract.Event.SelectionEnded -> state.copy(selectedIds = null, isSelectionDateSheetVisible = false)
            is PlanContract.Event.SelectionChanged -> state.copy(selectedIds = event.ids)
            is PlanContract.Event.SelectionDateSheetChanged -> state.copy(isSelectionDateSheetVisible = event.visible)
        }

    private fun PlanContract.State.pruneSelection(): PlanContract.State {
        val selected = selectedIds ?: return this
        val selectable = selectableTasks.mapTo(mutableSetOf()) { it.id }
        if (selectable.isEmpty()) return copy(selectedIds = null, isSelectionDateSheetVisible = false)
        val pruned = selected.intersect(selectable)
        return copy(selectedIds = pruned, isSelectionDateSheetVisible = isSelectionDateSheetVisible && pruned.isNotEmpty())
    }

    private fun endSelection() {
        if (currentState.selectedIds != null) dispatch(PlanContract.Event.SelectionEnded)
    }

    private fun PlanContract.Intent.isIgnoredInSelection(): Boolean = when (this) {
        is PlanContract.Intent.SelectDay,
        is PlanContract.Intent.ShowWeek,
        is PlanContract.Intent.ToggleDone,
        is PlanContract.Intent.ToggleTaskExpanded,
        is PlanContract.Intent.ReorderAnytime,
        is PlanContract.Intent.CheckSubtask,
        is PlanContract.Intent.OpenTask,
        is PlanContract.Intent.OpenEvent,
        is PlanContract.Intent.ChangeViewMode,
        is PlanContract.Intent.DropTask,
        is PlanContract.Intent.ResizeTask,
        is PlanContract.Intent.DropEvent,
        is PlanContract.Intent.ResizeEvent,
        PlanContract.Intent.OpenAdd,
        -> true
        else -> false
    }

    private fun PlanContract.State.stillPending(event: PlanContract.Event.DayLoaded): Map<String, LocalTime?> {
        if (event.day != day) return emptyMap()
        val emitted = event.tasks.associateBy { it.id }
        return pendingStarts.filter { (id, start) -> emitted[id]?.let { it.startTime != start } == true }
    }

    // 아래쪽 점은 시작이 그대로라 시작만 비교하면 새 길이가 방출되기 전에 대기 값이 지워진다 — 둘 다 같아야 뺀다.
    private fun PlanContract.State.stillResizing(event: PlanContract.Event.DayLoaded): Map<String, PlanContract.PendingResize> {
        if (event.day != day) return emptyMap()
        val emitted = event.tasks.associateBy { it.id }
        return pendingResizes.filter { (id, resize) ->
            emitted[id]?.let { it.startTime != resize.startTime || it.estimatedMinutes != resize.minutes } == true
        }
    }

    private fun PlanContract.State.stillPlacingEvents(event: PlanContract.Event.DayLoaded): Map<String, PlanContract.EventPlacement> {
        if (event.day != day) return emptyMap()
        val emitted = event.events.associateBy { it.occurrenceKey }
        return pendingEvents.filter { (key, placed) ->
            emitted[key]?.let { it.placement != placed } == true
        }
    }

    private fun selectDay(day: LocalDate) {
        if (day == currentState.selectedDay) return
        dispatch(PlanContract.Event.DaySelected(day))
        requestedDay.value = day
        if (day == logicalToday()) todayViewPending = true
    }

    // 복귀와 오늘로 바꾼 뒤 첫 로드에서만 한 번 남긴다 — Room 재방출은 pending이 꺼져 있어 지나간다.
    private fun recordTodayViewedIfPending() {
        val state = currentState
        if (!todayViewPending || !state.isDayLoaded || state.day != state.selectedDay || state.selectedDay != logicalToday()) return
        todayViewPending = false
        viewModelScope.launch { engagementRepository.recordTodayTasksViewed(logicalTodayKey()) }
    }

    // 페이저가 상태를 따라가 멈춘 경우의 에코는 이미 그 주를 고른 상태라 건너뛴다.
    private fun showWeek(monday: LocalDate) {
        if (weekOf(currentState.selectedDay).first() == monday) return
        selectDay(if (monday == weekOf(currentState.today).first()) currentState.today else monday)
    }

    private fun openTask(
        id: String,
        fromReminder: Boolean = false,
        entry: PlanRequest? = null,
        onRead: () -> Unit = {},
    ) {
        openJob?.cancel()
        // 이미 열린 블록을 다시 누르면 다시 읽지 않는다 — 읽으면 편집 중인 초안을 저장된 값으로 덮는다.
        if (currentState.edit?.origin?.id == id) {
            onRead()
            entry?.let(analyticsHelper::logPlanEntry)
            return
        }
        openJob = viewModelScope.launch {
            val task = planRepository.getTaskDetail(id)
            onRead()
            if (task == null) return@launch
            if (fromReminder) {
                dispatch(PlanContract.Event.AddClosed)
                task.plannedFor?.let(::selectDay)
            }
            dispatch(PlanContract.Event.EditOpened(PlanEditUiState(origin = task, draft = task)))
            entry?.let(analyticsHelper::logPlanEntry)
            val isSplit = task.subtasks.isNotEmpty()
            analyticsHelper.logPlanTaskDetailViewed(taskId = task.id, isSample = task.isSample, isSplit = isSplit)
            analyticsHelper.logPlanTodoEditOpened(taskId = task.id, isSample = task.isSample, isSplit = isSplit)
        }
    }

    private fun closeEdit() {
        openJob?.cancel()
        dispatch(PlanContract.Event.EditClosed)
    }

    private fun updateDraft(transform: (PlanTaskDetail) -> PlanTaskDetail) {
        val draft = currentState.edit?.draft ?: return
        dispatch(PlanContract.Event.DraftChanged(transform(draft)))
    }

    private fun PlanTaskDetail.mapSubtask(subtaskId: String, transform: (PlanSubtask) -> PlanSubtask) =
        copy(subtasks = subtasks.map { if (it.id == subtaskId) transform(it) else it })

    /**
     * 시트는 바로 닫고(열린 ModalBottomSheet은 자체 window라 채팅 탭으로 넘어가는 동안 그 위를 덮는다) [afterCommit]은 쓰기가 끝난 뒤에 부른다 —
     * 챗은 진입 때 제목을 한 번만 읽고, AI가 붙인 하위 할 일을 낡은 초안이 덮으면 안 된다.
     * 저장 직전 재확인에서 할 일이 사라졌으면 사라진 id로 이동하지 않도록 부르지 않는다.
     */
    private fun commitEditAndClose(afterCommit: (PlanEditUiState) -> Unit = {}) {
        val edit = currentState.edit ?: return
        closeEdit()
        viewModelScope.launch {
            if (edit.isDirty && !commitEdit(edit)) return@launch
            afterCommit(edit)
        }
    }

    /** 할 일이 그새 사라져 쓰지 못했으면 false. */
    private suspend fun commitEdit(edit: PlanEditUiState): Boolean {
        // 시트에서 저장한 값을 실행 취소가 동작 전 값으로 덮지 않게 한다. 저장 앞뒤에 진행 중이던 동작도 기록하지 않는다.
        discardUndo()
        // 순차 쓰기를 NonCancellable로 끝내 VM이 지워져도 반쯤 남기지 않는다.
        val result = withContext(NonCancellable) { savePlanEditUseCase(edit.origin, edit.draft) }
        discardUndo()
        if (result == null) return false
        val saved = result.task
        val origin = edit.origin
        val existingIds = origin.subtasks.mapTo(mutableSetOf()) { it.id }
        saved.subtasks.filter { it.id !in existingIds }.forEach { row ->
            analyticsHelper.logPlanSubtaskCreated(
                taskId = row.id,
                parentId = saved.id,
                isSample = origin.isSample,
                sizeAtCreation = row.estimatedMinutes,
                titleLength = row.title.length,
            )
            if (row.isDone) {
                analyticsHelper.logPlanTaskStatusChanged(
                    taskId = row.id,
                    isSample = origin.isSample,
                    toDone = true,
                    sizeAtCreation = row.estimatedMinutes,
                    subtaskCount = 0,
                    completedSubtasks = 0,
                    parentId = saved.id,
                )
            }
        }
        logEditTransitions(origin, saved)
        analyticsHelper.logPlanTaskEdited(
            origin = origin,
            saved = saved,
            elapsedMs = edit.openedAt.elapsedNow().inWholeMilliseconds,
        )
        // 거절돼도 기록한다 — 거절은 열 때 있던 알림까지 지운다.
        analyticsHelper.logPlanReminderChanged(
            taskId = origin.id,
            isSample = origin.isSample,
            before = origin.remindAt,
            after = saved.remindAt,
        )
        if (result.isReminderRejected) {
            setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_reminder_past)))
        }
        return true
    }

    /** 조건은 [SavePlanEditUseCase]의 쓰기 분기와 같아야 한다. */
    private fun logEditTransitions(origin: PlanTaskDetail, saved: PlanTaskDetail) {
        if (saved.isDone != origin.isDone) {
            analyticsHelper.logPlanTaskStatusChanged(
                taskId = origin.id,
                isSample = origin.isSample,
                toDone = saved.isDone,
                sizeAtCreation = origin.estimatedMinutes,
                subtaskCount = origin.subtasks.size,
                completedSubtasks = origin.subtasks.count { it.isDone },
            )
        }
        val stored = origin.subtasks.associateBy { it.id }
        saved.subtasks.forEach { row ->
            val before = stored[row.id] ?: return@forEach
            if (row.isDone != before.isDone) {
                analyticsHelper.logPlanTaskStatusChanged(
                    taskId = before.id,
                    isSample = origin.isSample,
                    toDone = row.isDone,
                    sizeAtCreation = before.estimatedMinutes,
                    subtaskCount = 0,
                    completedSubtasks = 0,
                    parentId = origin.id,
                )
            }
        }
    }

    private fun toggleDone(taskId: String) {
        // 스냅샷은 쓰기 전에 뜬다. Room 재방출이 먼저 도착하면 완료된 행에서 읽어 from이 뒤집힌다.
        taskCompletionJobs.remove(taskId)?.let { pending ->
            pending.cancel()
            dispatch(PlanContract.Event.TaskCompletionCancelled(taskId))
            return
        }
        if (taskId in currentState.completingTaskIds) return
        val task = currentState.tasks.firstOrNull { it.id == taskId } ?: return
        val toDone = !task.isDone
        // 목록만 할 일 탭처럼 체크를 제자리에 잠깐 보인 뒤 쓴다. 바로 쓰면 체크와 완료됨 섹션으로의 이동이 한 프레임에 겹친다.
        if (toDone && currentState.viewMode == PlanViewMode.LIST) {
            dispatch(PlanContract.Event.TaskCompletionStarted(taskId))
            taskCompletionJobs[taskId] = viewModelScope.launch {
                delay(TASK_COMPLETION_HOLD_MS)
                taskCompletionJobs -= taskId
                dispatch(PlanContract.Event.TaskCompletionHoldEnded(taskId))
                withContext(NonCancellable) { writeDone(task, toDone = true) }
            }
            return
        }
        viewModelScope.launch { writeDone(task, toDone) }
    }

    private suspend fun writeDone(task: PlanTask, toDone: Boolean) {
        runCatchingCancellable { planRepository.setTaskDone(task.id, task.plannedFor, toDone) }
            .onSuccess { changed ->
                if (changed) {
                    analyticsHelper.logPlanTaskStatusChanged(
                        taskId = task.id,
                        isSample = task.isSample,
                        toDone = toDone,
                        sizeAtCreation = task.estimatedMinutes,
                        subtaskCount = task.subtaskCount,
                        completedSubtasks = task.completedSubtaskCount,
                    )
                } else {
                    dispatch(PlanContract.Event.TaskCompletionCancelled(task.id))
                }
            }
            .onFailure {
                dispatch(PlanContract.Event.TaskCompletionCancelled(task.id))
                setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_check_failed)))
            }
    }

    private fun dropTask(taskId: String, startTime: LocalTime?) {
        val task = currentState.tasks.firstOrNull { it.id == taskId } ?: return
        // ponytail: 저장소가 찍는 놓은 시각과 몇 ms 어긋난다. 그 사이에 시작하는 일정만 방출 때 칸이 바뀐다.
        dispatch(PlanContract.Event.TaskDropped(task.id, startTime, Instant.now().toUtcIsoMillis()))
        // 길이를 알 수 없어 기본 길이로 그려지는 할 일은 그 길이를 소요시간으로 남긴다 — 시트와 블록이 같은 값을 보인다.
        val isDefaultLength = (task.estimatedMinutes ?: 0) <= 0 && task.subtaskMinutesSum <= 0
        writePlacement(
            task,
            startTime,
            if (startTime != null && isDefaultLength) {
                EstimatedMinutesWrite.Set(DEFAULT_BLOCK_MINUTES)
            } else {
                EstimatedMinutesWrite.Keep
            },
            if (startTime == null) DroppedAtWrite.Keep else DroppedAtWrite.Stamp,
            revert = PlanContract.Event.DropReverted(task.id, startTime),
            failed = PlanContract.SideEffect.DropFailed(task.id),
        ) { placed ->
            when {
                startTime == null -> PlanContract.UndoMessage.ToAnytime
                placed.startTimeBefore == null -> PlanContract.UndoMessage.Placed(task.title, startTime)
                else -> PlanContract.UndoMessage.Moved(startTime)
            }
        }
    }

    private fun resizeTask(taskId: String, startTime: LocalTime, minutes: Int) {
        val task = currentState.tasks.firstOrNull { it.id == taskId } ?: return
        val resize = PlanContract.PendingResize(startTime, minutes)
        dispatch(PlanContract.Event.TaskResized(task.id, resize))
        writePlacement(
            task,
            startTime,
            EstimatedMinutesWrite.Set(minutes),
            DroppedAtWrite.Keep,
            revert = PlanContract.Event.ResizeReverted(task.id, resize),
            failed = PlanContract.SideEffect.ResizeFailed(task.id),
        ) { placed ->
            val fromTop = startTime != placed.startTimeBefore
            PlanContract.UndoMessage.Resized(
                minutesDelta = minutes - blockMinutes(placed.estimatedMinutesBefore, task.subtaskMinutesSum),
                edge = if (fromTop) startTime else startTime.plusMinutes(minutes.toLong()),
                fromTop = fromTop,
            )
        }
    }

    private fun writePlacement(
        task: PlanTask,
        startTime: LocalTime?,
        minutes: EstimatedMinutesWrite,
        droppedAt: DroppedAtWrite,
        revert: PlanContract.Event,
        failed: PlanContract.SideEffect,
        message: (PlacedPlanTask) -> PlanContract.UndoMessage,
    ) {
        val dropId = ++actionSeq
        invalidateUndo()
        viewModelScope.launch {
            runCatchingCancellable {
                planRepository.placeTask(task.id, task.plannedFor, startTime, minutes, ReminderMove.Shift, droppedAt)
            }
                .onSuccess { placed ->
                    when {
                        placed == null -> revertPlacement(revert, failed)
                        // 저장 완료 순서가 뒤집혀도 마지막 의도의 놓기만 되돌릴 기록으로 남긴다.
                        dropId == actionSeq -> {
                            lastAction = LastAction.Drop(dropId, task.id, task.plannedFor, placed)
                            setSideEffect(PlanContract.SideEffect.ShowUndo(dropId, message(placed)))
                        }
                    }
                }
                .onFailure {
                    crashReporter.recordException(it)
                    revertPlacement(revert, failed)
                }
        }
    }

    private fun revertPlacement(revert: PlanContract.Event, failed: PlanContract.SideEffect) {
        dispatch(revert)
        setSideEffect(failed)
    }

    private fun dropEvent(key: String, startTime: LocalTime) {
        placeEvent(key, startTime, minutes = null, failed = PlanContract.SideEffect.DropFailed(key, isEvent = true))
    }

    private fun resizeEvent(key: String, startTime: LocalTime, minutes: Int) {
        placeEvent(key, startTime, minutes, PlanContract.SideEffect.ResizeFailed(key))
    }

    private fun placeEvent(key: String, startTime: LocalTime, minutes: Int?, failed: PlanContract.SideEffect) {
        val state = currentState
        val event = state.shownEvents.firstOrNull { it.key == key && it.isWritable } ?: return
        val occurrenceKey = event.occurrenceKey
        if (occurrenceKey in state.writingEventKeys) return
        val day = state.day
        val zone = ZoneId.systemDefault()
        val dayStart = day.atStartOfDay(zone).toInstant()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        val wallStart = day.atTime(startTime)
        val begin = when {
            minutes == null -> event.moveStart(startTime, zone)
            wallStart == event.start -> Instant.ofEpochMilli(event.beginMillis)
            else -> wallStart.atZone(zone).toInstant()
        }
        val end = if (minutes == null) {
            begin.plus(event.elapsedDuration)
        } else {
            val wallEnd = wallStart.plusMinutes(minutes.toLong())
            if (wallEnd == event.end) Instant.ofEpochMilli(event.endMillis) else wallEnd.atZone(zone).toInstant()
        }
        if (begin < dayStart || end > dayEnd || end < begin || (minutes != null && end == begin)) {
            setSideEffect(failed)
            return
        }
        val placed = PlanContract.EventPlacement(begin.toEpochMilli(), end.toEpochMilli())
        val previous = state.pendingEvents[occurrenceKey]
        val ref = state.writtenEventRefs[occurrenceKey] ?: event.ref
        val actionId = ++actionSeq
        invalidateUndo()
        dispatch(PlanContract.Event.EventWriting(occurrenceKey, true))
        dispatch(PlanContract.Event.EventPlaced(occurrenceKey, placed))
        viewModelScope.launch {
            try {
            runCatchingCancellable { eventRepository.setEventTime(ref, placed.beginMillis, placed.endMillis) }
                .onSuccess { written ->
                    if (written != ref) {
                        dispatch(PlanContract.Event.EventWritten(occurrenceKey, written))
                    }
                    if (actionId != actionSeq) return@onSuccess
                    lastAction = LastAction.EventMoved(actionId, written, occurrenceKey, event.placement)
                    val target = event.withPlacement(placed)
                    val message = if (minutes == null) {
                        PlanContract.UndoMessage.Moved(target.start.toLocalTime())
                    } else {
                        val fromTop = startTime != event.start.toLocalTime()
                        PlanContract.UndoMessage.Resized(
                            minutesDelta = target.minutes - event.minutes,
                            edge = if (fromTop) target.start.toLocalTime() else target.end.toLocalTime(),
                            fromTop = fromTop,
                        )
                    }
                    setSideEffect(PlanContract.SideEffect.ShowUndo(actionId, message))
                }
                .onFailure {
                    if (it !is PlanCalendarWriteException && it !is SecurityException) crashReporter.recordException(it)
                    revertPlacement(PlanContract.Event.EventPlacementReverted(occurrenceKey, placed, previous), failed)
                    setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(it.eventWriteMessage())))
                }
            } finally {
                dispatch(PlanContract.Event.EventWriting(occurrenceKey, false))
            }
        }
    }

    private fun Throwable.eventWriteMessage(): Int = when {
        this is SecurityException -> R.string.plan_event_move_no_permission
        this !is PlanCalendarWriteException -> R.string.plan_event_move_failed
        else -> when (reason) {
            PlanCalendarWriteException.Reason.CALENDAR_MISSING -> R.string.plan_event_move_calendar_missing
            PlanCalendarWriteException.Reason.EVENT_MISSING -> R.string.plan_event_move_not_found
            PlanCalendarWriteException.Reason.SYNC_OFF -> R.string.plan_event_move_sync_off
        }
    }

    private fun moveTasks(taskIds: List<String>, day: LocalDate, startTime: LocalTime?, remindBeforeMinutes: Int?) {
        val tasks = currentState.tasks.filter { it.id in taskIds }
        if (tasks.isEmpty()) return
        val schedules = tasks.map { task ->
            val remindAt = if (startTime == null) {
                // 시작 시각이 없으면 알림 시각의 기준이 없어 지금 알림을 그대로 둔다.
                task.remindAt
            } else {
                remindBeforeMinutes?.let { day.atWallClock(startTime).minus(Duration.ofMinutes(it.toLong())) }
            }
            PlanTaskSchedule(task.id, day, startTime, remindAt)
        }
        // 옮기기가 앞선 놓기·조절을 대신한다. 남은 대기 값은 같은 시각의 방출을 기다리며 옮긴 값을 덮는다.
        dispatch(PlanContract.Event.PendingPlacementsCleared(tasks.mapTo(mutableSetOf()) { it.id }))
        val tasksById = tasks.associateBy { it.id }
        val schedulesById = schedules.associateBy { it.id }
        startAction { actionId ->
            val changes = planRepository.setSchedules(schedules)
            if (changes.isEmpty()) return@startAction null
            val moved = changes.map { change ->
                val id = change.before.id
                val remindAtAfter = schedulesById.getValue(id).remindAt.takeUnless { change.isReminderRejected }
                val isSample = tasksById.getValue(id).isSample
                analyticsHelper.logPlanReminderChanged(id, isSample, before = change.before.remindAt, after = remindAtAfter)
                MovedTask(before = change.before, isSample = isSample, remindAtAfter = remindAtAfter)
            }
            LastAction.Moved(actionId, moved) to
                PlanContract.UndoMessage.TasksMoved(day, count = changes.size, isReminderRejected = changes.any { it.isReminderRejected })
        }
    }

    private fun deleteTasks(taskIds: List<String>) {
        if (taskIds.isEmpty()) return
        startAction { actionId ->
            val deletion = planRepository.deleteAll(taskIds)
            if (deletion.ids.isEmpty()) return@startAction null
            LastAction.Deleted(actionId, deletion) to PlanContract.UndoMessage.TasksDeleted(count = deletion.ids.size)
        }
    }

    private fun startAction(write: suspend (actionId: Long) -> Pair<LastAction, PlanContract.UndoMessage>?) {
        val actionId = ++actionSeq
        invalidateUndo()
        viewModelScope.launch {
            runCatchingCancellable { withContext(NonCancellable) { write(actionId) } }
                .onSuccess { result ->
                    // 저장 완료 순서가 뒤집혀도 마지막 의도의 동작만 되돌릴 기록으로 남긴다.
                    if (result == null || actionId != actionSeq) return@onSuccess
                    val (action, message) = result
                    lastAction = action
                    setSideEffect(PlanContract.SideEffect.ShowUndo(actionId, message))
                }
                .onFailure { crashReporter.recordException(it) }
        }
    }

    private fun undo(actionId: Long) {
        val action = lastAction?.takeIf { it.id == actionId } ?: return
        lastAction = null
        if (action is LastAction.EventMoved) dispatch(PlanContract.Event.EventWriting(action.key, true))
        viewModelScope.launch {
            withContext(NonCancellable) {
                runCatchingCancellable { revert(action) }
                    .onSuccess { if (!it) setSideEffect(PlanContract.SideEffect.UndoFailed) }
                    .onFailure {
                        if (it !is SecurityException) crashReporter.recordException(it)
                        setSideEffect(PlanContract.SideEffect.UndoFailed)
                    }
            }
        }
    }

    /** 되돌릴 할 일이 그새 사라졌으면 false. */
    private suspend fun revert(action: LastAction): Boolean = when (action) {
        is LastAction.Drop -> {
            val before = action.placed
            planRepository.placeTask(
                action.taskId,
                action.day,
                before.startTimeBefore,
                EstimatedMinutesWrite.Set(before.estimatedMinutesBefore),
                ReminderMove.Restore(before.remindAtBefore),
                DroppedAtWrite.Set(before.droppedAtBefore),
            ) != null
        }
        is LastAction.Moved -> {
            val changes = planRepository.setSchedules(action.tasks.map { it.before }).associateBy { it.before.id }
            action.tasks.forEach { moved ->
                val change = changes[moved.before.id] ?: return@forEach
                analyticsHelper.logPlanReminderChanged(
                    moved.before.id,
                    moved.isSample,
                    before = moved.remindAtAfter,
                    after = moved.before.remindAt.takeUnless { change.isReminderRejected },
                )
            }
            changes.isNotEmpty()
        }
        is LastAction.Deleted -> planRepository.restoreAll(action.deletion.ids, action.deletion.deletedAt) > 0
        is LastAction.EventMoved -> {
            val previous = currentState.pendingEvents[action.key]
            val isVisible = currentState.events.any { it.occurrenceKey == action.key }
            if (isVisible) dispatch(PlanContract.Event.EventPlaced(action.key, action.before))
            try {
                eventRepository.setEventTime(action.ref, action.before.beginMillis, action.before.endMillis)
                true
            } catch (e: Exception) {
                if (isVisible) dispatch(PlanContract.Event.EventPlacementReverted(action.key, action.before, previous))
                if (e !is PlanCalendarWriteException) throw e
                false
            } finally {
                dispatch(PlanContract.Event.EventWriting(action.key, false))
            }
        }
    }

    private fun discardUndo() {
        actionSeq++
        invalidateUndo()
    }

    private fun invalidateUndo() {
        if (lastAction == null) return
        lastAction = null
        setSideEffect(PlanContract.SideEffect.DismissUndo)
    }

    // 끄는 도중 캘린더가 빠지면 끌던 블록과 놓을 자리가 함께 사라진다. 읽기 전(null)에는 바꿀 보기가 없다.
    private fun changeViewMode(mode: PlanViewMode, isDragging: Boolean) {
        if (isDragging || currentState.viewMode == null || mode == currentState.viewMode) return
        writePreference {
            planRepository.setViewMode(mode)
            analyticsHelper.logPlanViewChanged(mode)
        }
    }

    private fun toggleListSection(section: PlanListSection) {
        val collapsed = section !in currentState.collapsedListSections
        writePreference { planRepository.setListSectionCollapsed(section, collapsed) }
    }

    private fun toggleTaskExpanded(taskId: String) {
        val task = currentState.tasks.firstOrNull { it.id == taskId } ?: return
        if (task.isDone) return
        val expanded = taskId !in currentState.expandedTaskIds
        writePreference { planRepository.setTaskExpanded(taskId, expanded) }
    }

    // 바로 쓰면 재방출이 같은 프레임에 체크와 행 접힘을 겹쳐 체크가 보이지 않는다.
    private fun checkSubtask(taskId: String, subtaskId: String) {
        subtaskCompletionJobs.remove(subtaskId)?.let { pending ->
            pending.cancel()
            dispatch(PlanContract.Event.SubtaskCompletionCancelled(subtaskId))
            return
        }
        // 미루기가 끝난 뒤 방출이 오기 전까지 행은 체크된 채 남는다. 다시 써서 계측이 겹치지 않게 한다.
        if (subtaskId in currentState.completingSubtaskIds) return
        val task = currentState.tasks.firstOrNull { it.id == taskId }?.takeUnless { it.isDone } ?: return
        val subtask = task.subtasks.firstOrNull { it.id == subtaskId }?.takeUnless { it.isDone } ?: return
        dispatch(PlanContract.Event.SubtaskCompletionStarted(subtaskId))
        subtaskCompletionJobs[subtaskId] = viewModelScope.launch {
            delay(SUBTASK_COMPLETION_HOLD_MS)
            // 하위 행과 상위 완료는 두 번에 나눠 쓰므로 중간에 끊으면 상위가 완료되지 않는다.
            subtaskCompletionJobs -= subtaskId
            dispatch(PlanContract.Event.SubtaskCompletionHoldEnded(subtaskId))
            withContext(NonCancellable) {
                runCatchingCancellable { planRepository.setSubtaskDone(subtaskId, true) }
                    .onSuccess {
                        analyticsHelper.logPlanTaskStatusChanged(
                            taskId = subtask.id,
                            isSample = task.isSample,
                            toDone = true,
                            sizeAtCreation = subtask.estimatedMinutes,
                            subtaskCount = 0,
                            completedSubtasks = 0,
                            parentId = task.id,
                        )
                    }
                    .onFailure {
                        dispatch(PlanContract.Event.SubtaskCompletionCancelled(subtaskId))
                        setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_check_failed)))
                    }
            }
        }
    }

    // 반영은 스토어 관찰이 한다. 쓰기가 실패하면 화면 상태는 그대로 남는다.
    private fun writePreference(write: suspend () -> Unit) {
        viewModelScope.launch {
            runCatchingCancellable { write() }
                .onFailure { crashReporter.recordException(it) }
        }
    }

    // 처리 순간의 오늘을 다시 읽는다 — State.today는 Resumed에서만 갱신돼 낡을 수 있다. 시트 초안은 저장하지 않고 버린다.
    private fun openToday() = openDay(logicalToday())

    private fun openDay(day: LocalDate) {
        dispatch(PlanContract.Event.AddClosed)
        closeEdit()
        selectDay(day)
    }

    private fun openAdd() {
        if (currentState.add != null) return
        dispatch(PlanContract.Event.AddOpened(PlanAddUiState(day = currentState.selectedDay, today = logicalToday())))
    }

    private fun submitAdd(title: String, memo: String?) {
        val add = currentState.add ?: return
        if (title.isBlank() || addInFlight) return
        addInFlight = true
        val day = add.day
        val start = add.startTime
        val before = add.remindBeforeMinutes
        val remindAt = if (day != null && start != null && before != null) {
            day.atWallClock(start).minus(Duration.ofMinutes(before.toLong()))
        } else {
            null
        }
        viewModelScope.launch {
            try {
                runCatchingCancellable {
                    planRepository.addTask(title, memo, add.day, add.startTime, add.estimatedMinutes, remindAt)
                }
                    .onSuccess { added ->
                        analyticsHelper.logPlanTaskCreated(
                            taskId = added.id,
                            sizeAtCreation = add.estimatedMinutes,
                            titleLength = title.trim().length,
                            memoLength = memo.orEmpty().trim().length,
                            isToday = logicalToday() == add.day,
                            hasStartTime = add.startTime != null,
                        )
                        dispatch(PlanContract.Event.AddClosed)
                        if (added.isReminderRejected) {
                            setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_reminder_past)))
                        } else {
                            analyticsHelper.logPlanReminderChanged(added.id, isSample = false, before = null, after = remindAt)
                        }
                    }
                    .onFailure {
                        crashReporter.recordException(it)
                        dispatch(PlanContract.Event.AddClosed)
                        setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_add_failed)))
                    }
            } finally {
                addInFlight = false
            }
        }
    }

    private sealed interface LastAction {
        val id: Long

        data class Drop(override val id: Long, val taskId: String, val day: LocalDate, val placed: PlacedPlanTask) : LastAction

        data class Moved(override val id: Long, val tasks: List<MovedTask>) : LastAction

        data class Deleted(override val id: Long, val deletion: PlanDeletion) : LastAction

        // key는 놓을 때의 대기 값 키다. 반복 회차면 ref가 가리키는 새 예외 회차와 다르다.
        data class EventMoved(
            override val id: Long,
            val ref: PlanCalendarEventRef,
            val key: String,
            val before: PlanContract.EventPlacement,
        ) : LastAction
    }

    private data class MovedTask(val before: PlanTaskSchedule, val isSample: Boolean, val remindAtAfter: Instant?)

    companion object {
        const val SUBTASK_COMPLETION_HOLD_MS = 500L

        // 할 일 탭(TodoViewModel.COMPLETION_HOLD_MS)과 같은 값이다.
        const val TASK_COMPLETION_HOLD_MS = 200L

        // 할 일 탭(TodoViewModel.CHAT_TASK_LIMIT)과 같은 값이다.
        const val CHAT_TASK_LIMIT = 10
    }
}

private fun List<PlanTask>.remainingSubtaskIds(): Set<String> =
    flatMapTo(mutableSetOf()) { task -> task.subtasks.filterNot { it.isDone }.map { it.id } }

private fun List<PlanTask>.remainingTaskIds(): Set<String> = filterNot { it.isDone }.mapTo(mutableSetOf()) { it.id }
