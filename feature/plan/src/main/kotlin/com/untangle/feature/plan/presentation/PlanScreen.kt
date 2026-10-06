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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

private val SectionGap = 11.dp

@Composable
internal fun PlanScreen(
    state: PlanContract.State,
    onIntent: (PlanContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
    drag: BlockDragState = remember { BlockDragState() },
) {
    val colors = UntangleTheme.colors

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background.gray)
                .statusBarsPadding(),
        ) {
            PlanHeader(
                selectedDay = state.selectedDay,
                onOpenSettings = { onIntent(PlanContract.Intent.OpenSettings) },
                onOpenAdd = { onIntent(PlanContract.Intent.OpenAdd) },
            )
            WeekStrip(
                days = state.weekDays,
                onSelectDay = { onIntent(PlanContract.Intent.SelectDay(it)) },
                modifier = Modifier.padding(top = SectionGap),
            )
            Box(
                modifier = Modifier
                    .padding(top = SectionGap)
                    .fillMaxWidth()
                    .height(UntangleTheme.dimens.hairline)
                    .background(colors.line.normal),
            )
            val anytime = remember(state.day, state.tasks, state.anytimeCollapsed, state.pendingStarts) { state.anytime }
            // 날짜마다 목록 스크롤을 새로 만든다(DayTimeline과 같다).
            key(state.day) {
                AnytimeRow(
                    anytime = anytime,
                    drag = drag,
                    onToggleCollapsed = { onIntent(PlanContract.Intent.ToggleAnytime) },
                    onToggleDone = { taskId -> onIntent(PlanContract.Intent.ToggleDone(taskId)) },
                    onOpenTask = { onIntent(PlanContract.Intent.OpenTask(it)) },
                    onDropTask = { taskId, startTime -> onIntent(PlanContract.Intent.DropTask(taskId, startTime)) },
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
        key(state.editSheetKey) {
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
