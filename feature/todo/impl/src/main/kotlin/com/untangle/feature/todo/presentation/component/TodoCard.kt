package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.common.time.toWallClockTime
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleCheckboxSize
import com.untangle.core.designsystem.component.UntangleIconSize
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.ExpandChevron
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.core.ui.component.estimateLabel
import com.untangle.core.ui.component.focusLabel
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.contract.state.SubtaskProgress
import com.untangle.feature.todo.presentation.contract.state.SubtaskUiState
import com.untangle.feature.todo.presentation.contract.state.TodoCardUiState
import com.untangle.feature.todo.presentation.util.reminderLabel
import java.time.Instant

private val DotSize = 3.dp

/**
 * 체크됐지만 아직 커밋 전인 행([TodoCardUiState.completing])은 **제자리에서** 완료 룩으로만 바뀌고,
 * 이동은 그 뒤 Room 방출이 한다.
 *
 * @param selected null이면 선택 모드가 아니다. 아니면 완료 체크 자리에 장식 선택 표시를 그린다.
 */
@Composable
internal fun TodoCard(
    card: TodoCardUiState,
    modifier: Modifier = Modifier,
    onToggle: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    onToggleSubtask: ((String) -> Unit)? = null,
    selected: Boolean? = null,
) {
    val dimens = UntangleTheme.dimens
    val active = card.active
    // 완료 카드의 회색 배경·체크·제목은 계획 탭 목록 카드와 같다.
    val backgroundColor by animateColorAsState(
        targetValue = when {
            selected == true -> UntangleTheme.colors.line.normal
            active -> UntangleTheme.colors.background.basic
            else -> UntangleTheme.colors.background.darkgray
        },
        label = "cardBackground",
    )

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
        backgroundColor = backgroundColor,
        contentPadding = PaddingValues(
            start = dimens.space4,
            end = dimens.space4,
            top = dimens.space2,
            bottom = dimens.space2,
        ),
    ) {
        when {
            !active -> CompletedCard(card = card, selected = selected, onToggle = onToggle)

            card.progress != null -> ActiveWithSubtasksCard(
                card = card,
                progress = card.progress,
                expanded = expanded,
                selected = selected,
                onToggle = onToggle,
                onToggleExpand = onToggleExpand,
                onToggleSubtask = onToggleSubtask,
            )

            else -> ActiveSimpleCard(card = card, selected = selected, onToggle = onToggle)
        }
    }
}

@Composable
private fun ActiveWithSubtasksCard(
    card: TodoCardUiState,
    progress: SubtaskProgress,
    expanded: Boolean,
    selected: Boolean?,
    onToggle: (() -> Unit)?,
    onToggleExpand: (() -> Unit)?,
    onToggleSubtask: ((String) -> Unit)?,
) {
    val dimens = UntangleTheme.dimens
    val completing = card.completing

    Column {
        CardTitleRow(
            title = card.title,
            titleColor = completingTitleColor(completing),
            strikethrough = completing,
            leading = { CardCheck(checked = completing, selected = selected, onToggle = onToggle) },
            trailing = onToggleExpand?.let { toggle ->
                {
                    ExpandChevron(
                        expanded = expanded,
                        onToggle = toggle,
                        contentDescription = if (expanded) {
                            stringResource(R.string.todo_card_cd_collapse_subtasks)
                        } else {
                            stringResource(R.string.todo_card_cd_expand_subtasks)
                        },
                        size = UntangleIconSize.large,
                        collapsedTint = UntangleTheme.colors.label.neutral,
                        expandedTint = UntangleTheme.colors.label.neutral,
                    )
                }
            },
        )

        CardMemoLine(memo = card.memo)

        CardMetaRow(minutes = card.minutes, progress = progress, remindAt = card.remindAt)

        if (onToggleSubtask != null && card.pendingSubtasks.isNotEmpty()) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                exit = ExitTransition.None,
            ) {
                Column {
                    Spacer(Modifier.height(dimens.space3))
                    SubtaskDivider()
                    card.pendingSubtasks.forEach { subtask ->
                        // key(id)가 하는 일: 완료된 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데,
                        // identity가 없으면 체크박스 애니메이션 상태까지 상속해 한 프레임 체크로 번쩍인다.
                        key(subtask.id) {
                            SubtaskRow(
                                subtask = subtask,
                                onToggle = { onToggleSubtask(subtask.id) },
                            )
                            SubtaskDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveSimpleCard(
    card: TodoCardUiState,
    selected: Boolean?,
    onToggle: (() -> Unit)?,
) {
    val completing = card.completing
    Column {
        CardTitleRow(
            title = card.title,
            titleColor = completingTitleColor(completing),
            strikethrough = completing,
            leading = { CardCheck(checked = completing, selected = selected, onToggle = onToggle) },
            trailing = null,
        )

        CardMemoLine(memo = card.memo)

        CardMetaRow(minutes = card.minutes, progress = null, remindAt = card.remindAt)
    }
}

@Composable
private fun CompletedCard(
    card: TodoCardUiState,
    selected: Boolean?,
    onToggle: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    val focusBadge = focusLabel(card.focusedSeconds)

    CardTitleRow(
        title = card.title,
        titleColor = colors.label.alternative,
        strikethrough = true,
        titleWeight = FontWeight.Medium,
        leading = { CardCheck(checked = true, selected = selected, onToggle = onToggle) },
        trailing = focusBadge?.let { badge -> { UntangleBadge(text = badge) } },
    )
}

@Composable
private fun CardTitleRow(
    title: String,
    titleColor: Color,
    leading: @Composable () -> Unit,
    trailing: @Composable (() -> Unit)?,
    strikethrough: Boolean = false,
    titleWeight: FontWeight? = null,
) {
    val titleStyle = UntangleTheme.typography.title3.copy(lineHeight = 23.sp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        leading()
        Text(
            text = title,
            // copy(fontWeight = null)은 title3의 SemiBold를 지우므로 굵기를 넘길 때만 바꾼다.
            style = if (titleWeight != null) titleStyle.copy(fontWeight = titleWeight) else titleStyle,
            color = titleColor,
            textDecoration = if (strikethrough) TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun completingTitleColor(completing: Boolean): Color {
    val colors = UntangleTheme.colors
    val color by animateColorAsState(
        targetValue = if (completing) colors.label.alternative else colors.label.strong,
        label = "cardTitleCompleting",
    )
    return color
}

@Composable
private fun CardCheck(
    checked: Boolean,
    selected: Boolean?,
    onToggle: (() -> Unit)?,
) {
    if (selected != null) {
        // 고르지 않은 원은 기본 테두리여야 해서 고를 때만 색을 넘긴다.
        UntangleCheckbox(
            checked = selected,
            onToggle = null,
            size = UntangleCheckboxSize.medium,
            color = if (selected) UntangleTheme.colors.label.strong else null,
        )
        return
    }
    if (onToggle == null) return
    val haptic = LocalHapticFeedback.current
    UntangleCheckbox(
        checked = checked,
        onToggle = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        size = UntangleCheckboxSize.medium,
        // 끝낸 체크는 보라가 아니라 회색으로 채운다. 빈 원은 기본 테두리다.
        color = if (checked) UntangleTheme.colors.label.assistive else null,
    )
}

/** 카드는 메모를 첫 줄만 보여준다 — 뒤에 더 있으면 말줄임표가 그 사실을 대신한다. */
@Composable
private fun CardMemoLine(memo: String?) {
    val text = memo?.takeIf { it.isNotBlank() } ?: return
    val line = remember(text) {
        val lines = text.lines()
        if (lines.size > 1) lines.first().trimEnd() + "…" else text
    }
    Spacer(Modifier.height(UntangleTheme.dimens.space1))
    Text(
        text = line,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.label.neutral,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = UntangleTheme.dimens.space8),
    )
}

/** 순서는 소요시간 · 하위작업 · 알림 시각 고정이고, 값이 있는 조각만(구분점도 그에 맞춰) 그린다. */
@Composable
private fun CardMetaRow(minutes: Int?, progress: SubtaskProgress?, remindAt: Instant?) {
    val colors = UntangleTheme.colors
    val pieces = listOfNotNull(
        minutes?.let { Triple(UntangleIcons.Time, estimateLabel(it), colors.label.secondary) },
        progress?.let { Triple(UntangleIcons.Link, "${it.done}/${it.total}", colors.label.secondary) },
        remindAt?.let { Triple(UntangleIcons.Alarm, reminderLabel(it.toWallClockTime()), colors.label.neutral) },
    )
    if (pieces.isEmpty()) return

    Spacer(Modifier.height(UntangleTheme.dimens.space2))
    Row(
        modifier = Modifier.padding(start = UntangleTheme.dimens.space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        pieces.forEachIndexed { index, (icon, text, textColor) ->
            if (index > 0) Dot()
            MetaLabel(icon = icon, text = text, textColor = textColor)
        }
    }
}

@Composable
private fun MetaLabel(icon: ImageVector, text: String, textColor: Color) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.label.secondary,
            modifier = Modifier.size(UntangleIconSize.small),
        )
        Text(
            text = text,
            style = UntangleTheme.typography.body4,
            color = textColor,
        )
    }
}

@Composable
private fun Dot() {
    Box(
        modifier = Modifier
            .size(DotSize)
            .background(UntangleTheme.colors.label.assistive, CircleShape),
    )
}

@Composable
private fun SubtaskDivider() {
    Box(
        modifier = Modifier
            .padding(start = UntangleTheme.dimens.space8)
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.label.disable),
    )
}

/** 커밋 전에도 완료 룩([SubtaskUiState.completing]) — Inbox는 미완료 행만 나열해, 유예 없이는 행이 손가락 아래에서 사라진다. */
@Composable
private fun SubtaskRow(
    subtask: SubtaskUiState,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val typography = UntangleTheme.typography
    val colors = UntangleTheme.colors
    val done = subtask.completing
    UntangleCheckRow(
        text = subtask.title,
        checked = done,
        onToggle = onToggle,
        checkSize = UntangleCheckboxSize.medium,
        textStyle = if (done) {
            typography.body3.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
        } else {
            typography.body3.copy(color = colors.label.normal)
        },
        modifier = modifier.padding(
            start = UntangleTheme.dimens.space8,
            top = UntangleTheme.dimens.space3,
            bottom = UntangleTheme.dimens.space3,
        ),
    )
}
