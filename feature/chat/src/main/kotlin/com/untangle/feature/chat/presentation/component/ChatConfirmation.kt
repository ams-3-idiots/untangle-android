package com.untangle.feature.chat.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxShape
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.chat.R
import com.untangle.feature.chat.presentation.contract.state.MessageUiState
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import com.untangle.feature.chat.presentation.util.plannedDateLine
import java.time.LocalDate

/**
 * dumped 턴이 새로 만든 항목 카드(Figma T1~T3) — 저장 전까지 기기에 없다. 저장하면 잠기고
 * 체크 토글도 함께 닫힌다: 이미 반영된 목록을 카드에서 다시 고르게 두면 무엇이 저장됐는지가
 * 스크롤백에서 사라진다.
 */
@Composable
internal fun DumpCardView(
    card: MessageUiState.DumpCard,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val checkedCount = card.items.count { it.id in card.checked }
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2)) {
            card.items.forEach { item ->
                key(item.id) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .rowToggleClickable(enabled = !card.saved, onClick = { onToggle(item.id) })
                            .padding(vertical = UntangleTheme.dimens.space2),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
                    ) {
                        UntangleCheckbox(
                            checked = item.id in card.checked,
                            onToggle = { if (!card.saved) onToggle(item.id) },
                            size = DumpCheckboxSize,
                            shape = UntangleCheckboxShape.Box,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
                        ) {
                            Text(
                                text = item.title,
                                style = UntangleTheme.typography.body1,
                                color = colors.label.normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            CardDateLine(item)
                        }
                    }
                }
            }
        }
        CardSaveButton(
            text = when {
                card.saved -> stringResource(R.string.chat_card_saved)
                checkedCount > 0 -> stringResource(R.string.chat_cta_save_count, checkedCount)
                else -> stringResource(R.string.chat_dump_card_save_empty)
            },
            onClick = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space5),
            enabled = !card.saved && checkedCount > 0,
        )
    }
}

/**
 * splited 턴의 부모 카드(Figma T4~T6) — 저장 전까지 기기에 없다. 하위 단계 행은 보여 주기만 하고
 * 고치는 자리는 연필이 여는 수정 시트(`EditSheet`)다(자체 window라 입력바와 커서가 경쟁하지 않는다).
 * 저장하면 카드가 잠긴다: 연필도 [다시 쪼개기]도 닫혀, 이미 반영된 하위 단계 위에 새 단계가 겹쳐
 * 쌓이거나 무엇을 저장했는지가 스크롤백에서 사라지는 경로를 막는다.
 */
@Composable
internal fun SplitCardView(
    card: MessageUiState.SplitCard,
    onEdit: () -> Unit,
    onSave: () -> Unit,
    onSplitMore: () -> Unit,
) {
    val colors = UntangleTheme.colors
    UntangleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = UntangleTheme.shapes.sm,
        contentPadding = PaddingValues(UntangleTheme.dimens.space4),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = UntangleTheme.dimens.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            ) {
                Text(
                    text = card.parent.title,
                    style = UntangleTheme.typography.subtitle1,
                    color = colors.label.normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // 날짜 없는 카드는 저장이 기준선의 날짜·시각을 그대로 두고, 기준선도 없으면 할 일 탭에 넣는다.
                val dated = card.parent.takeIf { it.plannedFor != null }
                    ?: card.baseline?.takeIf { it.plannedFor != null }?.copy(estimatedMinutes = card.parent.estimatedMinutes)
                if (dated != null) {
                    CardDateLine(dated)
                } else {
                    Text(
                        text = stringResource(R.string.chat_card_date_none),
                        style = UntangleTheme.typography.caption1,
                        color = colors.label.alternative,
                    )
                }
            }
            if (!card.saved && !card.superseded) RowEditButton(onEdit)
        }
        FieldDivider()
        Column(
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
            modifier = Modifier.padding(top = UntangleTheme.dimens.space3),
        ) {
            card.subtasks.forEach { subtask ->
                key(subtask.id) { SubtaskRow(subtask) }
            }
        }
        if (!card.superseded) Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = UntangleTheme.dimens.space3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
        ) {
            CardSaveButton(
                text = if (card.saved) {
                    stringResource(R.string.chat_card_saved)
                } else {
                    stringResource(R.string.chat_split_card_save)
                },
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
                enabled = !card.saved,
            )
            if (!card.saved) {
                CardRetryButton(text = stringResource(R.string.chat_cta_split_more), onClick = onSplitMore)
            }
        }
    }
}

@Composable
private fun CardDateLine(task: TaskUiState) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val dateLine = context.plannedDateLine(
        plannedFor = task.plannedFor,
        plannedTime = task.plannedTime,
        estimatedMinutes = task.estimatedMinutes,
        today = today,
    ) ?: return
    val dateStyle = UntangleTheme.typography.caption1
    // 한 줄에 다 들어가지 않으면 시각을 통째로 둘째 줄로 내린다.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
        dateLine.toList().filterNotNull().forEach {
            Text(text = it, style = dateStyle, color = UntangleTheme.colors.label.neutral)
        }
    }
}

@Composable
private fun SubtaskRow(subtask: SubtaskUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Box(
            modifier = Modifier.size(UntangleTheme.dimens.space5),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(SubtaskBulletSize)
                    .clip(CircleShape)
                    .background(UntangleTheme.colors.label.alternative),
            )
        }
        Text(
            text = subtask.title,
            style = UntangleTheme.typography.body3,
            color = UntangleTheme.colors.label.normal,
            modifier = Modifier.weight(1f),
        )
    }
}

/* ===== Shared card controls ===== */

private val DumpCheckboxSize = 22.dp

private val SubtaskBulletSize = 5.dp

/**
 * 행 전체 = 토글. ripple 대신 무표시 — 상태 변화는 체크 글리프가 말한다.
 */
@Composable
private fun Modifier.rowToggleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = Role.Checkbox,
        onClick = onClick,
    )
}

@Composable
private fun FieldDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.line.light),
    )
}

@Composable
private fun RowEditButton(onEdit: () -> Unit) {
    Icon(
        imageVector = UntangleIcons.Pen,
        contentDescription = stringResource(R.string.chat_action_edit),
        tint = UntangleTheme.colors.label.alternative,
        modifier = Modifier
            .size(UntangleIconSize.medium)
            .pressScaleClickable(onClick = onEdit),
    )
}

/**
 * In-card primary save button — Figma는 violet rounded-10 사각형이라 pill 아톰이 아니다.
 * 비활성은 연회색 위 회색 글자다(흰 글자면 라벨이 배경에 묻혀 왜 못 누르는지가 안 읽힌다).
 */
@Composable
private fun CardSaveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(UntangleTheme.shapes.sm)
            .background(if (enabled) colors.primary.normal else colors.background.darkgray)
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space2),
    ) {
        Text(
            text = text,
            style = UntangleTheme.typography.label2,
            color = if (enabled) colors.staticWhite else colors.label.alternative,
        )
    }
}

@Composable
private fun CardRetryButton(text: String, onClick: () -> Unit) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
        modifier = Modifier.pressScaleClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = UntangleIcons.Refresh,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(UntangleIconSize.small),
        )
        Text(text = text, style = UntangleTheme.typography.caption2, color = colors.label.alternative)
    }
}
