package com.untangle.feature.plan.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.DateSheet
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.core.ui.component.SelectionActionBar
import com.untangle.core.ui.component.SelectionHeader
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.presentation.component.AnytimeRow
import com.untangle.feature.plan.presentation.component.BlockDragOverlay
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.component.DayTimeline
import com.untangle.feature.plan.presentation.component.LocalPlanViewTransition
import com.untangle.feature.plan.presentation.component.EventSheet
import com.untangle.feature.plan.presentation.component.PlanAddSheet
import com.untangle.feature.plan.presentation.component.PlanHeader
import com.untangle.feature.plan.presentation.component.PlanListView
import com.untangle.feature.plan.presentation.component.PlanViewTransitionArea
import com.untangle.feature.plan.presentation.component.PlanViewTransitionScope
import com.untangle.feature.plan.presentation.component.WeekStrip
import com.untangle.feature.plan.presentation.component.planViewTransitionSpec
import com.untangle.feature.plan.presentation.component.dayLabel
import com.untangle.feature.plan.presentation.contract.PlanContract
import com.untangle.feature.plan.presentation.contract.state.PlanListUiState
import com.untangle.feature.plan.presentation.util.schedule
import java.time.Instant

private class AnytimeHeightAnchor {
    var height: Int? = null
}

@Composable
internal fun PlanScreen(
    state: PlanContract.State,
    onIntent: (PlanContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
    drag: BlockDragState = remember { BlockDragState() },
) {
    val colors = UntangleTheme.colors
    val weekScrollEnabled by remember(drag) { derivedStateOf { !drag.isGesturing } }
    var todayRequests by remember { mutableIntStateOf(0) }
    val selectedIds = state.selectedIds
    val list = remember(
        state.day,
        state.tasks,
        state.collapsedListSections,
        state.expandedTaskIds,
        state.completingSubtaskIds,
        state.completingTaskIds,
        state.pendingStarts,
        state.pendingResizes,
    ) { state.list }
    val selectableIds = remember(list, state.day) { list.selectableTasks(state.day).mapTo(mutableSetOf()) { it.id } }

    BackHandler(enabled = selectedIds != null) { onIntent(PlanContract.Intent.EndSelection) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background.gray)
                .statusBarsPadding(),
        ) {
            if (selectedIds != null) {
                SelectionHeader(
                    count = selectedIds.size,
                    onClose = { onIntent(PlanContract.Intent.EndSelection) },
                    onToggleSelectAll = { onIntent(PlanContract.Intent.ToggleSelectAll) },
                )
            } else {
                PlanHeader(
                    selectedDay = state.selectedDay,
                    viewMode = state.viewMode,
                    onYearMonthClick = {
                        onIntent(PlanContract.Intent.SelectDay(state.today))
                        todayRequests++
                    },
                    onChangeViewMode = { onIntent(PlanContract.Intent.ChangeViewMode(it, isDragging = drag.isGesturing)) },
                    onNavigateToNotice = { onIntent(PlanContract.Intent.NavigateToNotice) },
                    onNavigateToSettings = { onIntent(PlanContract.Intent.NavigateToSettings) },
                    onOpenAdd = { onIntent(PlanContract.Intent.OpenAdd) },
                    onSelectTasks = { onIntent(PlanContract.Intent.StartSelection) }
                        .takeIf { selectableIds.isNotEmpty() },
                )
            }
            WeekStrip(
                state = state,
                onSelectDay = { onIntent(PlanContract.Intent.SelectDay(it)) },
                onShowWeek = { onIntent(PlanContract.Intent.ShowWeek(it)) },
                userScrollEnabled = weekScrollEnabled,
                todayRequests = todayRequests,
                enabled = selectedIds == null,
                modifier = Modifier.padding(top = UntangleTheme.dimens.space2),
            )
            Box(
                modifier = Modifier
                    .padding(top = UntangleTheme.dimens.space2)
                    .fillMaxWidth()
                    .height(UntangleTheme.dimens.hairline)
                    .background(colors.line.normal),
            )
            val viewMode = state.shownViewMode
            if (viewMode == null || !state.isDayLoaded) {
                // 첫 상태를 모두 읽기 전에는 본문을 그리지 않는다 — 나눠 도착하면 탭 전환 도중 본문이 여러 번 다시 배치된다.
                // 읽은 첫 보기는 전환 없이 그린다.
                Spacer(Modifier.weight(1f))
            } else {
                val area = remember { PlanViewTransitionArea() }
                // 넘어가는 카드가 헤더·날짜 줄 위로 그려지지 않게 전환 영역에서 자른다.
                SharedTransitionLayout(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds()
                        .onPlaced { area.coordinates = it }
                        .testTag(PLAN_BODY_TEST_TAG),
                ) {
                    AnimatedContent(
                        targetState = viewMode,
                        transitionSpec = { fadeIn(planViewTransitionSpec()) togetherWith fadeOut(planViewTransitionSpec()) },
                        label = "planViewMode",
                    ) { mode ->
                        val transition = remember(this@SharedTransitionLayout, this@AnimatedContent, area) {
                            PlanViewTransitionScope(this@SharedTransitionLayout, this@AnimatedContent, area)
                        }
                        CompositionLocalProvider(LocalPlanViewTransition provides transition) {
                            when (mode) {
                                PlanViewMode.LIST -> PlanListBody(state, list, selectableIds, onIntent)
                                PlanViewMode.CALENDAR -> PlanCalendarBody(state = state, onIntent = onIntent, drag = drag)
                            }
                        }
                    }
                }
            }
            if (selectedIds != null) {
                SelectionActionBar(
                    enabled = selectedIds.isNotEmpty(),
                    chatEnabled = state.selectionChatIds.isNotEmpty(),
                    onMoveDate = { onIntent(PlanContract.Intent.OpenSelectionDateSheet) },
                    onChat = { onIntent(PlanContract.Intent.SendSelectedToChat) },
                    onDelete = { onIntent(PlanContract.Intent.DeleteTasks(selectedIds.toList())) },
                )
            }
        }
        BlockDragOverlay(drag)
    }

    if (selectedIds != null && state.isSelectionDateSheetVisible) {
        key(state.selectionDateSheetKey) {
            DateSheet(
                day = null,
                startTime = null,
                remindBeforeMinutes = null,
                today = state.today,
                onConfirm = { day, startTime, remindBeforeMinutes ->
                    onIntent(PlanContract.Intent.MoveTasks(selectedIds.toList(), day, startTime, remindBeforeMinutes))
                },
                onDismiss = { onIntent(PlanContract.Intent.CloseSelectionDateSheet) },
            )
        }
    }

    state.openEvent?.let { event ->
        EventSheet(
            event = event,
            onOpenInCalendar = { onIntent(PlanContract.Intent.OpenEventInCalendar) },
            onDismiss = { onIntent(PlanContract.Intent.CloseEvent) },
        )
    }

    state.add?.let { add ->
        key(state.addSheetKey) {
            PlanAddSheet(
                add = add,
                onMinutesChange = { onIntent(PlanContract.Intent.ChangeAddMinutes(it)) },
                onScheduleConfirm = { day, time, remindBeforeMinutes ->
                    onIntent(PlanContract.Intent.ConfirmAddSchedule(day, time, remindBeforeMinutes))
                },
                onSubmit = { title, memo -> onIntent(PlanContract.Intent.SubmitAdd(title, memo)) },
                onDismiss = { onIntent(PlanContract.Intent.CloseAdd) },
            )
        }
    }

    state.edit?.let {
        // 알림 탭은 열린 시트를 닫지 않고 다른 할 일로 바꾸므로 id로도 시트를 새로 만든다 — 키 없는 remember 필드가 이전 할 일의 글자를 남긴다.
        key(state.editSheetKey, it.origin.id) {
            val draft = it.draft
            val interval = draft.schedule.reminderInterval()
            EditSheet(
                title = draft.title,
                onTitleChange = { title -> onIntent(PlanContract.Intent.DraftTitleChanged(title)) },
                estimatedMinutes = draft.estimatedMinutes,
                onEstimateChange = { minutes -> onIntent(PlanContract.Intent.DraftMinutesChanged(minutes)) },
                // 끌어 놓기 전까지 행 순서는 화면 파티션일 뿐이다. 놓으면 이 순서가 초안이 되고, 저장할 때 그대로 쓴다.
                subtasks = draft.subtasks.partition { s -> !s.isDone }
                    .let { (pending, completed) -> pending + completed.recentlyCompletedFirst { s -> s.completedAt } }
                    .map { s -> EditSheetSubtask(s.id, s.title, s.isDone, s.focusedSeconds) },
                onAddSubtask = { title -> onIntent(PlanContract.Intent.DraftAddSubtask(title)) },
                onRenameSubtask = { id, title -> onIntent(PlanContract.Intent.DraftUpdateSubtaskTitle(id, title)) },
                onToggleSubtask = { id -> onIntent(PlanContract.Intent.DraftToggleSubtask(id)) },
                onDeleteSubtask = { id -> onIntent(PlanContract.Intent.DraftDeleteSubtask(id)) },
                onReorderSubtasks = { ids -> onIntent(PlanContract.Intent.DraftReorderSubtasks(ids)) },
                memo = draft.memo.orEmpty(),
                onMemoChange = { memo -> onIntent(PlanContract.Intent.DraftMemoChanged(memo)) },
                isDirty = it.isDirty,
                isDiscardDialogVisible = it.isDiscardDialogVisible,
                onRequestClose = { onIntent(PlanContract.Intent.RequestCloseEdit) },
                onSave = { onIntent(PlanContract.Intent.SaveEdit) },
                onDiscard = { onIntent(PlanContract.Intent.ConfirmDiscard) },
                isDone = draft.isDone,
                onToggleDone = { onIntent(PlanContract.Intent.DraftToggleDone) },
                schedule = EditSheetSchedule(
                    day = draft.plannedFor,
                    dayLabel = dayLabel(draft.plannedFor, state.today),
                    today = state.today,
                    startTime = draft.startTime,
                    remindBeforeMinutes = interval,
                    remindAt = draft.remindAt?.toWallClockTime(),
                    onChange = { day, time, before -> onIntent(PlanContract.Intent.DraftScheduleChanged(day, time, before)) },
                    onStartTimeChange = { time ->
                        onIntent(PlanContract.Intent.DraftScheduleChanged(draft.plannedFor, time, interval))
                    },
                    onReminderChange = { before -> onIntent(PlanContract.Intent.DraftReminderBeforeChanged(before)) },
                    onClear = { onIntent(PlanContract.Intent.DraftScheduleChanged(null, null, null)) },
                ),
                focusedSeconds = draft.focusedSeconds,
                onSplit = if (it.origin.isSample) null else ({ onIntent(PlanContract.Intent.SplitTask) }),
                onDelete = { onIntent(PlanContract.Intent.DeleteFromEdit) },
                onStartTimer = { onIntent(PlanContract.Intent.StartFocusTimer) },
            )
        }
    }
}

@Composable
private fun PlanListBody(
    state: PlanContract.State,
    list: PlanListUiState,
    selectableIds: Set<String>,
    onIntent: (PlanContract.Intent) -> Unit,
) {
    // 날짜마다 목록 스크롤을 새로 만든다(DayTimeline과 같다).
    key(state.day) {
        PlanListView(
            list = list,
            selectedIds = state.selectedIds,
            selectableIds = selectableIds,
            onToggleSelected = { onIntent(PlanContract.Intent.ToggleSelected(it)) },
            onToggleSection = { onIntent(PlanContract.Intent.ToggleListSection(it)) },
            onToggleDone = { onIntent(PlanContract.Intent.ToggleDone(it)) },
            onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
            onToggleExpanded = { onIntent(PlanContract.Intent.ToggleTaskExpanded(it)) },
            onReorderAnytime = { onIntent(PlanContract.Intent.ReorderAnytime(it)) },
            onCheckSubtask = { taskId, subtaskId -> onIntent(PlanContract.Intent.CheckSubtask(taskId, subtaskId)) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun PlanCalendarBody(state: PlanContract.State, onIntent: (PlanContract.Intent) -> Unit, drag: BlockDragState) {
    Column(modifier = Modifier.fillMaxSize()) {
        val anytime = remember(state.day, state.tasks, state.events, state.anytimeCollapsed, state.pendingStarts) { state.anytime }
        // 날짜마다 목록 스크롤을 새로 만든다(DayTimeline과 같다).
        key(state.day) {
            val anchor = remember { AnytimeHeightAnchor() }
            AnytimeRow(
                anytime = anytime,
                drag = drag,
                onToggleCollapsed = { onIntent(PlanContract.Intent.ToggleAnytime) },
                onToggleDone = { taskId -> onIntent(PlanContract.Intent.ToggleDone(taskId)) },
                onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
                onOpenEvent = { onIntent(PlanContract.Intent.OpenEvent(it)) },
                onDropTask = { taskId, startTime -> onIntent(PlanContract.Intent.DropTask(taskId, startTime)) },
                // 바뀌는 내용의 부모라 자식의 현재 높이를 본다. 놓기 직후의 변화만 넘기고, Column이 weight 없는 줄을 타임라인보다 먼저 측정해 같은 패스에서 갚힌다.
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val previous = anchor.height
                    if (previous != null && placeable.height != previous && drag.dropResizePending) {
                        drag.timelineShiftPx += placeable.height - previous
                        drag.dropResizePending = false
                    }
                    anchor.height = placeable.height
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
            )
        }
        DayTimeline(
            state = state,
            onIntent = onIntent,
            onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
            drag = drag,
            modifier = Modifier.weight(1f),
        )
    }
}

/** `BaselineProfileGenerator.kt`가 이 문자열을 하드코딩으로 복제한다 — 리네임 시 동반 수정. */
private const val PLAN_BODY_TEST_TAG = "plan_body"

/** 완료 시각이 없는 행은 순서를 판정할 근거가 없어 맨 아래로 간다. */
private fun <T> List<T>.recentlyCompletedFirst(completedAt: (T) -> Instant?): List<T> =
    sortedWith(compareByDescending(nullsFirst()) { completedAt(it) })
