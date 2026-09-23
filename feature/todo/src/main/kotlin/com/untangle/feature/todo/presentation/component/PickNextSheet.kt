package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.PickCandidateUiState
import com.untangle.feature.todo.presentation.contract.state.PickRowUiState
import com.untangle.feature.todo.presentation.contract.state.PickSheetUiState

internal const val PICK_ROW_TEST_TAG = "pick_row"
internal const val PICK_CONFIRM_TEST_TAG = "pick_confirm"

// Figma 실측의 1회성 치수 — UntangleDimens 슬롯에 대응하지 않는다.
private val SelectedBorder = 1.5.dp
private val TrailingIconSize = 16.dp
private val PendingRingSize = 20.dp
private val PendingRowMinHeight = 34.dp

/**
 * '다음으로'는 펼친 세트나 고른 단독 행 바로 아래에만 둔다 — 고른 것이 없을 때 누를 수 있는
 * 버튼을 내보내지 않는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickNextSheet(
    candidates: List<PickCandidateUiState>,
    sheet: PickSheetUiState,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val dimens = UntangleTheme.dimens
    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.ClosePickSheet) }) {
        Text(
            text = stringResource(R.string.todo_pick_title),
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
            modifier = Modifier.padding(top = dimens.space3),
        )
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = dimens.space5),
        ) {
            items(candidates, key = { it.parentId }) { candidate ->
                val isSelected = sheet.selectedParentId == candidate.parentId
                Column {
                    when (candidate) {
                        is PickCandidateUiState.Set -> SetRow(
                            candidate = candidate,
                            isExpanded = isSelected,
                            onClick = { onIntent(TodoContract.Intent.SelectPickRow(candidate.parentId)) },
                        )

                        is PickCandidateUiState.Single -> SingleRow(
                            candidate = candidate,
                            isSelected = isSelected,
                            onClick = { onIntent(TodoContract.Intent.SelectPickRow(candidate.parentId)) },
                        )
                    }
                    if (isSelected) {
                        UntangleButton(
                            text = stringResource(R.string.todo_pick_confirm),
                            onClick = { onIntent(TodoContract.Intent.PickNext(candidate.actionId)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = dimens.space3, bottom = dimens.space1)
                                .testTag(PICK_CONFIRM_TEST_TAG),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 탭은 헤더 Row 만 받는다 — 하위 행은 표시 전용이고 체크 원처럼 보이는 링도 장식이라,
 * 바깥을 누르게 두면 스펙이 탭 대상이 아니라고 정한 행이 눌린다.
 */
@Composable
private fun SetRow(
    candidate: PickCandidateUiState.Set,
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .candidateFrame(isSelected = isExpanded, background = colors.background.basic)
            .testTag(PICK_ROW_TEST_TAG),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space1),
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(onClick = onClick)
                .padding(horizontal = dimens.space4, vertical = dimens.space4),
        ) {
            Text(
                text = candidate.title,
                style = UntangleTheme.typography.subtitle1,
                color = colors.label.strong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            SubtaskCount(completed = candidate.completedCount, total = candidate.totalCount)
            if (!isExpanded) {
                Icon(
                    imageVector = UntangleIcons.ArrowRight,
                    contentDescription = null,
                    tint = colors.label.alternative,
                    modifier = Modifier
                        .padding(start = dimens.space1)
                        .size(TrailingIconSize),
                )
            }
        }
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimens.space4)
                    .height(dimens.hairline)
                    .background(colors.label.disable),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(dimens.space1 / 2),
                modifier = Modifier.padding(
                    start = dimens.space2,
                    end = dimens.space2,
                    top = dimens.space2,
                    bottom = dimens.space2,
                ),
            ) {
                candidate.pending.forEachIndexed { index, row ->
                    PendingRow(row = row, isNextUp = index == 0)
                }
            }
        }
    }
}

@Composable
private fun PendingRow(
    row: PickRowUiState,
    isNextUp: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = PendingRowMinHeight)
            .clip(UntangleTheme.shapes.sm)
            .background(if (isNextUp) colors.background.lightViolet else Color.Transparent)
            .padding(horizontal = dimens.space3, vertical = dimens.space1),
    ) {
        Box(
            modifier = Modifier
                .size(PendingRingSize)
                .border(dimens.hairline, colors.label.assistive, CircleShape),
        )
        Text(
            text = row.title,
            style = UntangleTheme.typography.body3,
            color = colors.label.normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isNextUp) {
            UntangleBadge(
                text = stringResource(R.string.todo_pick_next_up),
                textStyle = UntangleTheme.typography.caption1,
            )
        }
    }
}

/** 하위를 전부 완료해 단독이 된 부모는 '하위 작업 없음' 대신 n/n 을 적는다 — 하위가 있었다는 사실이 지워진다. */
@Composable
private fun SingleRow(
    candidate: PickCandidateUiState.Single,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .candidateFrame(
                isSelected = isSelected,
                background = if (isSelected) colors.background.lightViolet else colors.background.basic,
            )
            .padding(horizontal = dimens.space4, vertical = dimens.space4)
            .testTag(PICK_ROW_TEST_TAG),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.title,
                style = UntangleTheme.typography.subtitle1,
                color = colors.label.strong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (candidate.subtaskCount == 0) {
                Text(
                    text = stringResource(R.string.todo_pick_no_subtasks),
                    style = UntangleTheme.typography.caption2,
                    color = colors.label.alternative,
                    modifier = Modifier.padding(top = dimens.space1),
                )
            }
        }
        if (candidate.subtaskCount > 0) {
            SubtaskCount(completed = candidate.subtaskCount, total = candidate.subtaskCount)
        }
    }
}

@Composable
private fun SubtaskCount(completed: Int, total: Int) {
    val colors = UntangleTheme.colors
    Icon(
        imageVector = UntangleIcons.Link,
        contentDescription = null,
        tint = colors.label.neutral,
        modifier = Modifier.size(TrailingIconSize),
    )
    Text(
        text = stringResource(R.string.todo_pick_subtask_count, completed, total),
        style = UntangleTheme.typography.body4,
        color = colors.label.neutral,
    )
}

@Composable
private fun Modifier.candidateFrame(isSelected: Boolean, background: Color): Modifier {
    val colors = UntangleTheme.colors
    val shape = UntangleTheme.shapes.lg
    return clip(shape)
        .background(background)
        .border(
            width = if (isSelected) SelectedBorder else UntangleTheme.dimens.hairline,
            color = if (isSelected) colors.primary.light else colors.label.disable,
            shape = shape,
        )
}
