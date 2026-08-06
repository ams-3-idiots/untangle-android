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
import androidx.compose.ui.res.stringResource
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
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo

// 목업(claude.ai/design `Tangle Prototype.dc.html`, "4. 오늘 할 일 (홈)") 실측의 1회성 미세 치수 —
// UntangleDimens 슬롯에 대응하지 않는다(카드는 아톰 28보다 타이트한 24 체크를 의도).
private val CardCheckSize = 24.dp

/**
 * 제목 텍스트 좌측 기준선 — 메모·메타 행·구분선·하위 행을 여기에 맞춰 들여쓴다
 * (체크 24 + 제목 행 gap 12 = 36dp; 목업 32px[체크 22 + gap 10]의 우리 치수 대응).
 */
private val CardContentIndent = CardCheckSize + 12.dp

private val MetaIconSize = 16.dp

/** 하위작업 펼침 chevron 한 변 — 목업 실측 16 대신 22(실기기 대조로 키움). */
private val ChevronSize = 22.dp

/** 22dp 글리프를 30dp 터치 타깃으로 넓히는 여백(4dp×2) — 시각 크기는 그대로. */
private val ChevronTouchPadding = 4.dp

private val DotSize = 3.dp

private val SubtaskRowVerticalPadding = 10.dp

private val SubtaskCheckSize = 18.dp

/**
 * 홈 카드 단일 진입점 — 상태·하위작업 유무로 3분기([ActiveWithSubtasksCard] / [ActiveSimpleCard] /
 * [CompletedCard]). 카드는 중요도를 인코딩하지 않는다(체크서클은 아톰 기본 중립색).
 *
 * @param expanded 하위작업 인라인 펼침 — 호출부가 `id !in collapsedIds`로 넘긴다(홈 기본 = 펼침).
 * @param completingIds 체크됐지만 아직 커밋 전인 행 id(`State.completingIds` 그대로) — 들어 있으면
 *   **제자리에서** 완료 룩으로만 바뀌고, 이동은 그 뒤 Room 방출이 한다. 부모/하위를 한 세트로 받는
 *   이유는 하위 행이 이 카드 안에서 렌더되기 때문.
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
    // 목업은 미완료 하위작업만 나열한다.
    val pendingSubtasks = if (hasSubtasks) todo.subtasks.filter { !it.isDone } else emptyList()
    val subtaskListOpen = hasSubtasks && expanded && onToggleSubtask != null && pendingSubtasks.isNotEmpty()

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
        // 목업 실측: padding `16 16`, 하위목록이 펼쳐진 카드만 `16 16 8`(마지막 구분선 뒤 여백 축소).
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

/** (A) ACTIVE + 하위작업 있음 — 펼침 토글은 제목 행 chevron 전용, 펼침만 애니메이션(접기 즉시 — 사용자 결정). */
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
    // 시간 라벨 = 남은 시간(완료 하위 차감). 저장된 총량은 편집 대상이라 상세 시트 칩이 그대로 보여준다.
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

        Spacer(Modifier.height(dimens.space2)) // 제목행↔메타행 (목업 6px 근사)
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
                        // key(id)가 하는 일: 완료된 행이 목록을 떠나면 다음 행이 슬롯을 물려받는데,
                        // identity가 없으면 체크박스 애니메이션 상태까지 상속해 한 프레임 체크로 번쩍인다.
                        key(subtask.id) {
                            SubtaskRow(
                                subtask = subtask,
                                // 커밋 전에도 체크로 그린다 — 행은 커밋이 isDone을 뒤집을 때에야 목록을 떠난다.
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

/** (B) ACTIVE + 하위작업 없음 — 예상 시간이 없으면 메타 행 자체를 그리지 않는다(제목 한 줄 카드). */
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

/**
 * (C) DONE = 채움 체크 + 취소선 / ARCHIVED = 체크 없이 ↻ 복원 힌트. 메모·메타·하위 미렌더.
 * 목업의 라벤더 완료 룩은 미채택(사용자 결정).
 */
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
                    contentDescription = stringResource(R.string.todo_card_cd_restore),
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

/** 완료 대기 중 제목색 strong→neutral 전이 — 취소선과 함께, 카드가 제자리에 있는 동안 "완료됨"으로 읽히게 하는 절반. */
@Composable
private fun completingTitleColor(completing: Boolean): Color {
    val colors = UntangleTheme.colors
    val color by animateColorAsState(
        targetValue = if (completing) colors.label.neutral else colors.label.strong,
        label = "cardTitleCompleting",
    )
    return color
}

/** 리딩 체크서클 — [onToggle] 없으면 그리지 않는다(체크가 곧 토글). 탭 햅틱: 완료는 화면을 안 보고도 확정감이 필요하다. */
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

/** 제목 아래 뮤트 메모(2줄 클램프) — ACTIVE 카드 전용. */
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

/** 목업 표기: 60분 미만 "n분", 이상 "n시간(+m분)" — 90 → "1시간 30분". */
private fun formatMinutes(minutes: Int): String {
    if (minutes < 60) return "${minutes}분"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "${hours}시간" else "${hours}시간 ${rest}분"
}

/** 하위작업 펼침 chevron — 펼침 상태에서 180° 회전. 카드 탭(상세 시트)보다 먼저 탭을 소비한다. */
@Composable
private fun ExpandChevron(expanded: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "cardChevron",
    )
    Icon(
        imageVector = UntangleIcons.ArrowDown,
        contentDescription = if (expanded) {
            stringResource(R.string.todo_card_cd_collapse_subtasks)
        } else {
            stringResource(R.string.todo_card_cd_expand_subtasks)
        },
        // 22dp로 키우니 보라가 과하게 튀어 메타 행과 같은 label.neutral(사용자 피드백).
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
 * 홈 카드 인라인 하위 행 — [UntangleCheckRow] 소비. [Subtask.estimatedMinutes]는 그리지 않는다
 * (사용자 결정 — 노출이 정해지면 이 렌더만 되살린다).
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

