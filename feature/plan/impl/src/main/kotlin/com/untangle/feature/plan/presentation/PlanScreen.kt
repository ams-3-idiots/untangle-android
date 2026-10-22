package com.untangle.feature.plan.presentation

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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.EditSheet
import com.untangle.core.ui.component.EditSheetSchedule
import com.untangle.core.ui.component.EditSheetSubtask
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.presentation.component.AnytimeRow
import com.untangle.feature.plan.presentation.component.BlockDragOverlay
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.component.DayTimeline
import com.untangle.feature.plan.presentation.component.PlanAddSheet
import com.untangle.feature.plan.presentation.component.PlanHeader
import com.untangle.feature.plan.presentation.component.PlanListView
import com.untangle.feature.plan.presentation.component.WeekStrip
import com.untangle.feature.plan.presentation.component.dayLabel
import com.untangle.feature.plan.presentation.contract.PlanContract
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

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background.gray)
                .statusBarsPadding(),
        ) {
            PlanHeader(
                selectedDay = state.selectedDay,
                onYearMonthClick = { onIntent(PlanContract.Intent.SelectDay(state.today)) },
                onNavigateToNotice = { onIntent(PlanContract.Intent.NavigateToNotice) },
                onNavigateToSettings = { onIntent(PlanContract.Intent.NavigateToSettings) },
                onOpenAdd = { onIntent(PlanContract.Intent.OpenAdd) },
            )
            WeekStrip(
                state = state,
                onSelectDay = { onIntent(PlanContract.Intent.SelectDay(it)) },
                onShowWeek = { onIntent(PlanContract.Intent.ShowWeek(it)) },
                userScrollEnabled = weekScrollEnabled,
                modifier = Modifier.padding(top = UntangleTheme.dimens.space2),
            )
            Box(
                modifier = Modifier
                    .padding(top = UntangleTheme.dimens.space2)
                    .fillMaxWidth()
                    .height(UntangleTheme.dimens.hairline)
                    .background(colors.line.normal),
            )
            when (state.viewMode) {
                PlanViewMode.LIST -> {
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
                    // 날짜마다 목록 스크롤을 새로 만든다(DayTimeline과 같다).
                    key(state.day) {
                        PlanListView(
                            list = list,
                            onToggleSection = { onIntent(PlanContract.Intent.ToggleListSection(it)) },
                            onToggleDone = { onIntent(PlanContract.Intent.ToggleDone(it)) },
                            onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
                            onToggleExpanded = { onIntent(PlanContract.Intent.ToggleTaskExpanded(it)) },
                            onCheckSubtask = { taskId, subtaskId -> onIntent(PlanContract.Intent.CheckSubtask(taskId, subtaskId)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                PlanViewMode.CALENDAR -> {
                    val anytime = remember(state.day, state.tasks, state.anytimeCollapsed, state.pendingStarts) { state.anytime }
                    // 날짜마다 목록 스크롤을 새로 만든다(DayTimeline과 같다).
                    key(state.day) {
                        val anchor = remember { AnytimeHeightAnchor() }
                        AnytimeRow(
                            anytime = anytime,
                            drag = drag,
                            onToggleCollapsed = { onIntent(PlanContract.Intent.ToggleAnytime) },
                            onToggleDone = { taskId -> onIntent(PlanContract.Intent.ToggleDone(taskId)) },
                            onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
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
                // 저장된 보기를 읽기 전에는 어느 보기도 그리지 않는다.
                null -> Spacer(Modifier.weight(1f))
            }
        }
        BlockDragOverlay(drag)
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
                // 행 순서는 화면 파티션일 뿐 — 저장된 `sort_order`를 재번호화하지 않는다.
                subtasks = draft.subtasks.partition { s -> !s.isDone }
                    .let { (pending, completed) -> pending + completed.recentlyCompletedFirst { s -> s.completedAt } }
                    .map { s -> EditSheetSubtask(s.id, s.title, s.isDone, s.focusedSeconds) },
                onAddSubtask = { title -> onIntent(PlanContract.Intent.DraftAddSubtask(title)) },
                onRenameSubtask = { id, title -> onIntent(PlanContract.Intent.DraftUpdateSubtaskTitle(id, title)) },
                onToggleSubtask = { id -> onIntent(PlanContract.Intent.DraftToggleSubtask(id)) },
                onDeleteSubtask = { id -> onIntent(PlanContract.Intent.DraftDeleteSubtask(id)) },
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
                onSplit = { onIntent(PlanContract.Intent.SplitTask) },
                onDelete = { onIntent(PlanContract.Intent.DeleteFromEdit) },
                onStartTimer = { onIntent(PlanContract.Intent.StartFocusTimer) },
            )
        }
    }
}

/** 완료 시각이 없는 행은 순서를 판정할 근거가 없어 맨 아래로 간다. */
private fun <T> List<T>.recentlyCompletedFirst(completedAt: (T) -> Instant?): List<T> =
    sortedWith(compareByDescending(nullsFirst()) { completedAt(it) })
