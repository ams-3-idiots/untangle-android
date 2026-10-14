package com.untangle.feature.plan.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.presentation.component.AnytimeRow
import com.untangle.feature.plan.presentation.component.BlockDragOverlay
import com.untangle.feature.plan.presentation.component.BlockDragState
import com.untangle.feature.plan.presentation.component.DayTimeline
import com.untangle.feature.plan.presentation.component.EditTaskSheet
import com.untangle.feature.plan.presentation.component.PlanAddSheet
import com.untangle.feature.plan.presentation.component.PlanHeader
import com.untangle.feature.plan.presentation.component.WeekStrip
import com.untangle.feature.plan.presentation.contract.PlanContract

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
                onOpenNotice = { onIntent(PlanContract.Intent.OpenNotice) },
                onOpenSettings = { onIntent(PlanContract.Intent.OpenSettings) },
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
            EditTaskSheet(
                draft = it.draft,
                today = state.today,
                isDiscardDialogVisible = it.isDiscardDialogVisible,
                isDirty = it.isDirty,
                onIntent = onIntent,
            )
        }
    }
}
