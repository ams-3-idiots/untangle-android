package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleExpandVisibility
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo

private val CardCheckSize = 24.dp

private val CardContentIndent = CardCheckSize + 12.dp

private val MetaIconSize = 16.dp

private val ChevronSize = 22.dp

/** 시각 크기는 두고 터치 타깃만 넓히는 여백 — [ExpandChevron]의 modifier 순서에 의존한다. */
private val ChevronTouchPadding = 4.dp

private val DotSize = 3.dp

private val SubtaskRowVerticalPadding = 10.dp

private val SubtaskCheckSize = 18.dp

/**
 * 카드는 중요도를 인코딩하지 않는다 — 체크서클은 아톰 기본 중립색.
 *
 * @param completingIds 체크됐지만 커밋 전인 행 id. 들어 있으면 **제자리에서** 완료 룩으로만 바뀌고
 *   이동은 그 뒤 Room 방출이 한다. 부모·하위를 한 세트로 받는 건 하위 행이 이 카드 안에서 렌더되기 때문.
 */
@Composable
internal fun TodoCard(
    todo: Todo,
    modifier: Modifier = Modifier,
    onToggle: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    onToggleSubtask: ((Subtask) -> Unit)? = null,
    completingIds: Set<String> = emptySet(),
) {
    val dimens = UntangleTheme.dimens
    val active = todo.status == TaskStatus.ACTIVE
    val completing = todo.id in completingIds
    val hasSubtasks = active && todo.subtasks.isNotEmpty()
    val pendingSubtasks = if (hasSubtasks) todo.subtasks.filter { !it.isDone } else emptyList()
    val subtaskListOpen = hasSubtasks && expanded && onToggleSubtask != null && pendingSubtasks.isNotEmpty()

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
        contentPadding = PaddingValues(
            start = dimens.space4,
            end = dimens.space4,
            top = dimens.space4,
            bottom = if (subtaskListOpen) dimens.space2 else dimens.space4,
        ),
    ) {
        when {
            !active -> CompletedCard(todo = todo, onToggle = onToggle)

            hasSubtasks -> ActiveWithSubtasksCard(
                todo = todo,
                pendingSubtasks = pendingSubtasks,
                expanded = expanded,
                completing = completing,
                completingIds = completingIds,
                onToggle = onToggle,
                onToggleExpand = onToggleExpand,
                onToggleSubtask = onToggleSubtask,
            )

            else -> ActiveSimpleCard(todo = todo, completing = completing, onToggle = onToggle)
        }
    }
}

@Composable
private fun ActiveWithSubtasksCard(
    todo: Todo,
    pendingSubtasks: List<Subtask>,
    expanded: Boolean,
    completing: Boolean,
    completingIds: Set<String>,
    onToggle: (() -> Unit)?,
    onToggleExpand: (() -> Unit)?,
    onToggleSubtask: ((Subtask) -> Unit)?,
) {
    val dimens = UntangleTheme.dimens
    val progress = todo.subtasks.progress()
    // 카드는 남은 시간(완료 하위 차감), 상세 시트 칩은 저장된 총량 — 편집 대상이라 깎으면 안 된다.
    val remaining = todo.subtasks.remainingMinutes(todo.estimatedMinutes)

    Column {
        CardTitleRow(
            title = todo.title,
            titleColor = completingTitleColor(completing),
            strikethrough = completing,
            leading = { CardCheck(checked = completing, onToggle = onToggle) },
            trailing = onToggleExpand?.let { toggle ->
                { ExpandChevron(expanded = expanded, onToggle = toggle) }
            },
        )

        CardMemoLine(memo = todo.memo)

        Spacer(Modifier.height(dimens.space2))
        CardMetaRow {
            if (remaining != null) TimeLabel(minutes = remaining)
            if (remaining != null && progress != null) Dot()
            if (progress != null) SubtaskCountLabel(progress = progress)
        }

        if (onToggleSubtask != null && pendingSubtasks.isNotEmpty()) {
            UntangleExpandVisibility(visible = expanded, animateCollapse = false) {
                Column {
                    Spacer(Modifier.height(dimens.space3))
                    SubtaskDivider()
                    pendingSubtasks.forEach { subtask ->
                        // key(id) 필수: 완료된 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데,
                        // identity가 없으면 체크박스 애니메이션 상태까지 상속해 한 프레임 체크로 번쩍인다.
                        key(subtask.id) {
                            SubtaskRow(
                                subtask = subtask,
                                completing = subtask.id in completingIds,
                                onToggle = { onToggleSubtask(subtask) },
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
    todo: Todo,
    completing: Boolean,
    onToggle: (() -> Unit)?,
) {
    val dimens = UntangleTheme.dimens
    Column {
        CardTitleRow(
            title = todo.title,
            titleColor = completingTitleColor(completing),
            strikethrough = completing,
            leading = { CardCheck(checked = completing, onToggle = onToggle) },
            trailing = null,
        )

        CardMemoLine(memo = todo.memo)

        todo.estimatedMinutes?.let { minutes ->
            Spacer(Modifier.height(dimens.space2))
            CardMetaRow { TimeLabel(minutes = minutes) }
        }
    }
}

/** 목업의 라벤더 완료 룩은 미채택 — 현행 룩 유지가 결정 사항이다. */
@Composable
private fun CompletedCard(
    todo: Todo,
    onToggle: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    val archived = todo.status == TaskStatus.ARCHIVED

    CardTitleRow(
        title = todo.title,
        titleColor = colors.label.neutral,
        strikethrough = !archived,
        leading = if (!archived) {
            { CardCheck(checked = true, onToggle = onToggle) }
        } else {
            null
        },
        trailing = if (archived) {
            {
                Icon(
                    imageVector = UntangleIcons.Refresh,
                    contentDescription = "복원",
                    tint = colors.label.neutral,
                    modifier = Modifier.size(CardCheckSize),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun CardTitleRow(
    title: String,
    titleColor: Color,
    leading: @Composable (() -> Unit)?,
    trailing: @Composable (() -> Unit)?,
    strikethrough: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        leading?.invoke()
        Text(
            text = title,
            style = UntangleTheme.typography.subtitle1,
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
        targetValue = if (completing) colors.label.neutral else colors.label.strong,
        label = "cardTitleCompleting",
    )
    return color
}

@Composable
private fun CardCheck(
    checked: Boolean,
    onToggle: (() -> Unit)?,
) {
    if (onToggle == null) return
    val haptic = LocalHapticFeedback.current
    UntangleCheckbox(
        checked = checked,
        onToggle = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        size = CardCheckSize,
    )
}

@Composable
private fun CardMemoLine(memo: String?) {
    val text = memo?.takeIf { it.isNotBlank() } ?: return
    Spacer(Modifier.height(UntangleTheme.dimens.space1))
    Text(
        text = text,
        style = UntangleTheme.typography.caption2,
        color = UntangleTheme.colors.label.neutral,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = CardContentIndent),
    )
}

@Composable
private fun CardMetaRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.padding(start = CardContentIndent),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        content = content,
    )
}

@Composable
private fun MetaLabel(icon: ImageVector, text: String) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.label.neutral,
            modifier = Modifier.size(MetaIconSize),
        )
        Text(
            text = text,
            style = UntangleTheme.typography.caption1,
            color = colors.label.neutral,
        )
    }
}

@Composable
private fun TimeLabel(minutes: Int) {
    MetaLabel(icon = UntangleIcons.Time, text = formatMinutes(minutes))
}

@Composable
private fun SubtaskCountLabel(progress: SubtaskProgress) {
    MetaLabel(icon = UntangleIcons.Link, text = "${progress.done}/${progress.total}")
}

@Composable
private fun Dot() {
    Box(
        modifier = Modifier
            .size(DotSize)
            .background(UntangleTheme.colors.label.assistive, CircleShape),
    )
}

private fun formatMinutes(minutes: Int): String {
    if (minutes < 60) return "${minutes}분"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "${hours}시간" else "${hours}시간 ${rest}분"
}

/** 카드 탭(상세 시트)보다 먼저 탭을 소비한다. */
@Composable
private fun ExpandChevron(expanded: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "cardChevron",
    )
    Icon(
        imageVector = UntangleIcons.ArrowDown,
        contentDescription = if (expanded) "하위 작업 접기" else "하위 작업 펼치기",
        tint = UntangleTheme.colors.label.neutral,
        modifier = Modifier
            .pressScaleClickable(onClick = onToggle)
            .padding(ChevronTouchPadding)
            .size(ChevronSize)
            .rotate(rotation),
    )
}

@Composable
private fun SubtaskDivider() {
    Box(
        modifier = Modifier
            .padding(start = CardContentIndent)
            .fillMaxWidth()
            .height(UntangleTheme.dimens.hairline)
            .background(UntangleTheme.colors.label.disable),
    )
}

/**
 * [Subtask.estimatedMinutes]는 의도적으로 그리지 않는다 — 노출이 정해지면 이 렌더만 되살린다.
 *
 * @param completing 커밋 전에도 완료 룩 — 홈은 미완료 행만 나열해, 유예 없이는 행이 손가락 아래에서 사라진다.
 */
@Composable
internal fun SubtaskRow(
    subtask: Subtask,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    completing: Boolean = false,
) {
    val typography = UntangleTheme.typography
    val colors = UntangleTheme.colors
    val done = subtask.isDone || completing
    UntangleCheckRow(
        text = subtask.title,
        checked = done,
        onToggle = onToggle,
        checkSize = SubtaskCheckSize,
        textStyle = if (done) {
            typography.body3.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
        } else {
            typography.body3.copy(color = colors.label.normal)
        },
        modifier = modifier.padding(
            start = CardContentIndent,
            top = SubtaskRowVerticalPadding,
            bottom = SubtaskRowVerticalPadding,
        ),
    )
}

