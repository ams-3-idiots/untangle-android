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

// "One-off micro adjustment" sizes measured off the design mock (claude.ai/design
// `Tangle Prototype.dc.html`, "4. 오늘 할 일 (홈)"). None maps cleanly onto a UntangleDimens slot
// (the card deliberately runs a tighter 24 check than the atom's 28).
/** 리딩 체크서클 / 보관함 복원 아이콘 지름 (#138에서 우선순위 틴트 은퇴 — 중립색). */
private val CardCheckSize = 24.dp

/**
 * 제목 텍스트 좌측 기준선 — 메모·메타 행·구분선·하위 행을 여기에 맞춰 들여쓴다
 * (체크 24 + 제목 행 gap 12 = 36dp; 목업 32px[체크 22 + gap 10]의 우리 치수 대응).
 */
private val CardContentIndent = CardCheckSize + 12.dp

/** 메타 행 글리프(시계·체인) 한 변 — 목업 실측 16. */
private val MetaIconSize = 16.dp

/** 하위작업 펼침 chevron 한 변 — 목업 실측 16에서 22로 키움(실기기 대조, #138). */
private val ChevronSize = 22.dp

/** 22dp 글리프를 30dp 터치 타깃으로 넓히는 여백(4dp×2) — 시각 크기는 그대로. */
private val ChevronTouchPadding = 4.dp

/** 메타 항목 사이 구분 점 — 목업 실측 3(구 4에서 축소). */
private val DotSize = 3.dp

/** 하위 행 상하 여백 — 목업 실측 `padding: 10px 0`. */
private val SubtaskRowVerticalPadding = 10.dp

/** 하위 행 체크 지름 — 목업 실측 18(카드 체크 24보다 작다). */
private val SubtaskCheckSize = 18.dp

/**
 * A single home card (#133, design mock "4. 오늘 할 일 (홈)"). One entry point, three clearly
 * separated layouts (D7 — 하위작업 유무로 분기):
 *
 *  - **(A) ACTIVE + 하위작업 있음** — [ActiveWithSubtasksCard]: 제목 행(체크 + 제목 +
 *    펼침 chevron) → 메타 행(🕐 예상 시간 · 🔗 완료/전체) → 구분선 + 미완료 하위 행 목록.
 *    진행률 바는 없다(체인 카운트가 대신한다).
 *  - **(B) ACTIVE + 하위작업 없음** — [ActiveSimpleCard]: 체크 + 제목, 예상 시간이 있을 때만 메타 한 줄.
 *    chevron·구분선·하위목록 없음.
 *  - **(C) DONE / ARCHIVED** — [CompletedCard]: #133 D1로 **현행 룩 유지**(목업의 라벤더 배경·보라
 *    제목 미채택). DONE = 채움 체크 + `label.neutral` 취소선 제목, ARCHIVED = 체크 없이
 *    trailing ↻ 복원 힌트. 메모·메타·하위 행은 그리지 않는다.
 *
 * #138: 카드는 더 이상 중요도를 인코딩하지 않는다 — 체크서클의 우선순위 틴트
 * (`colors.priority(importance).strong`, #99)가 은퇴하고 아톰 기본 중립색으로 그린다.
 *
 * @param expanded 하위작업 인라인 펼침 여부. 호출부가 `id !in collapsedIds`로 넘긴다 — 홈 기본은
 *   **펼침**(#133, 목업 `c1open: true`).
 * @param completingIds 체크됐지만 아직 커밋되지 않은 행들의 id (#147, `State.completingIds` 그대로).
 *   이 카드나 그 하위 행이 여기 들어 있으면 **제자리에** 있으면서 체크·취소선·뮤트된 제목만 완료된
 *   모습으로 바뀐다 — 그 뒤 Room 방출이 카드를 완료 자리로 옮기거나(부모) 미완료 목록에서
 *   빼낸다(하위). 부모/하위를 한 세트로 받는 이유는 하위 행이 이 카드 안에서 렌더되기 때문.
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
    // The mock lists 미완료 하위작업만 (`cardSubs = dsubs.filter(!done)`).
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

/**
 * (A) ACTIVE + 하위작업 있음. Title row carries the only chevron in the card; the meta row shows
 * 🕐 예상 시간 (있을 때) · 🔗 완료/전체 and is **not** clickable (the chevron owns the toggle).
 * The subtask list slides open (collapse is instant — 사용자 요청 #116 후속).
 */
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
            val estimate = todo.estimatedMinutes
            // 목업: [🕐 2시간] · [🔗 2/5] — 구분 점은 양쪽 항목이 다 있을 때만.
            if (estimate != null) TimeLabel(minutes = estimate)
            if (estimate != null && progress != null) Dot()
            if (progress != null) SubtaskCountLabel(progress = progress)
        }

        if (onToggleSubtask != null && pendingSubtasks.isNotEmpty()) {
            UntangleExpandVisibility(visible = expanded, animateCollapse = false) {
                Column {
                    Spacer(Modifier.height(dimens.space3))
                    // 목업: 구분선 → 하위 행 → (행마다) 구분선.
                    SubtaskDivider()
                    pendingSubtasks.forEach { subtask ->
                        // key(id) is load-bearing (#147): when a completed row leaves this list its
                        // successor slides into the same slot, and without an identity it would
                        // **inherit that row's checkbox animation state** — the next step flashed
                        // checked for a frame. Keying ties the animation to the subtask.
                        key(subtask.id) {
                            SubtaskRow(
                                subtask = subtask,
                                // Checked in place while its write is still pending — the row only
                                // leaves this list once the commit flips `isDone`.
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

/**
 * (B) ACTIVE + 하위작업 없음 — 체크 + 제목뿐. 예상 시간이 없으면 메타 행 자체를 그리지 않아
 * 제목 한 줄짜리 카드가 된다.
 */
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
 * (C) DONE / ARCHIVED — **현행 룩 그대로**(#133 D1): 흰 카드 위에 DONE = **채움** 체크(#138에서
 * 중요도 틴트 은퇴 — 아톰 기본색) + `label.neutral` 취소선 제목, ARCHIVED = 체크 없이 trailing ↻
 * 복원 힌트 + `label.neutral` 제목.
 * 메모·메타·하위 행은 렌더하지 않는다.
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
        // Archived cards restore on tap — a trailing ↻ hint (no leading check).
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

/**
 * The shared card title row: an optional [leading] control (the priority check), the weighted title
 * and an optional [trailing] slot (chevron / 복원 힌트). Gap 12dp, vertically centred — the mock's
 * `align-items: center`.
 */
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

/**
 * 활성 카드 제목 색 — 완료 대기(#147) 동안 `label.strong` → `label.neutral`로 넘어간다. 취소선이
 * 즉시 그어지는 것과 함께, 카드가 아직 제자리에 있는 동안 "완료됨"으로 읽히게 하는 절반이다.
 */
@Composable
private fun completingTitleColor(completing: Boolean): Color {
    val colors = UntangleTheme.colors
    val color by animateColorAsState(
        targetValue = if (completing) colors.label.neutral else colors.label.strong,
        label = "cardTitleCompleting",
    )
    return color
}

/**
 * The leading check-circle. **#138에서 우선순위 UI가 은퇴** — 체크서클은 더 이상 중요도를 인코딩하지
 * 않고 아톰 기본 중립색(ring `label.disable` / fill `primary.normal`)으로 그린다(#99의
 * `colors.priority(importance).strong` 틴트 폐기; 저장된 importance 값·컬럼은 그대로 유지된다).
 * Renders nothing without an [onToggle] — the check is the toggle.
 *
 * 탭에는 가벼운 햅틱을 붙인다(#147): 완료는 화면을 보지 않고도 확정감이 필요한 유일한 카드 동작이다.
 */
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

/** §92 memo — a muted secondary line under the title (2-line clamp), ACTIVE only. Null-safe. */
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

/** The meta row shell — indented under the title ([CardContentIndent] = mock `margin-left: 32px`). */
@Composable
private fun CardMetaRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.padding(start = CardContentIndent),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        content = content,
    )
}

/** One `[icon] [text]` meta item — the muted caption pair the meta row is built from. */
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

/** 🕐 예상 시간 ("2시간" / "1시간 30분" / "25분"). */
@Composable
private fun TimeLabel(minutes: Int) {
    MetaLabel(icon = UntangleIcons.Time, text = formatMinutes(minutes))
}

/** 🔗 하위작업 진행 ("2/5") — the mock's chain glyph + count (진행률 바를 대체한다). */
@Composable
private fun SubtaskCountLabel(progress: SubtaskProgress) {
    MetaLabel(icon = UntangleIcons.Link, text = "${progress.done}/${progress.total}")
}

/** A tiny separator dot between two meta items. */
@Composable
private fun Dot() {
    Box(
        modifier = Modifier
            .size(DotSize)
            .background(UntangleTheme.colors.label.assistive, CircleShape),
    )
}

/**
 * Renders the estimate the way the mock does: 60분 미만은 분, 그 이상은 시간(+나머지 분).
 * "90 → 1시간 30분", "120 → 2시간", "25 → 25분".
 *
 * `internal`(파일 밖으로 한 칸) — 하위 행 시간(#157)이 홈 카드와 상세 시트 양쪽에서 같은 표기를
 * 써야 하므로, `TodoSheets.kt`도 이 포맷을 소비한다(피처 내부 한 곳에서만 정의).
 */
internal fun formatMinutes(minutes: Int): String {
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
        contentDescription = if (expanded) "하위 작업 접기" else "하위 작업 펼치기",
        // 보통 색(회색 계열) — 22dp로 키우고 나니 보라가 과하게 튀어 카드 메타 행과 같은
        // `label.neutral`로 맞췄다(사용자 피드백, #138).
        tint = UntangleTheme.colors.label.neutral,
        modifier = Modifier
            .pressScaleClickable(onClick = onToggle)
            .padding(ChevronTouchPadding)
            .size(ChevronSize)
            .rotate(rotation),
    )
}

/** 하위목록 구분선 — 제목 기준선부터 시작하는 1px 헤어라인(목업 `margin-left: 32px`). */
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
 * One inline subtask row: the shared core:ui [UntangleCheckRow] (leading circle check + title) at
 * the mock's tighter 18dp check / 14 Medium label, indented to the title baseline. The done look is
 * expressed via `textStyle` (the row's contract) — home only lists 미완료 rows, but the branch keeps
 * the component honest for other callers.
 *
 * @param completing 체크됐지만 아직 커밋 전 (#147) — 저장된 `isDone`과 무관하게 완료된 모습으로
 *   그린다. 홈은 미완료 행만 나열하므로, 이 유예가 없으면 행이 손가락 아래에서 즉시 사라진다.
 *
 * #157: AI 쪼개기가 채운 예상 시간이 있으면 행 끝(trailing 슬롯)에 읽기 전용으로 붙는다 — 제목은
 * 그대로 `weight(1f)`(셸 소유)라 긴 제목은 여전히 자기 폭을 다 쓰고 시간만 뒤에 밀린다.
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
    val estimate = subtask.estimatedMinutes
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
        trailing = if (estimate != null) {
            { SubtaskEstimateLabel(minutes = estimate, done = done) }
        } else {
            null
        },
        modifier = modifier.padding(
            start = CardContentIndent,
            top = SubtaskRowVerticalPadding,
            bottom = SubtaskRowVerticalPadding,
        ),
    )
}

/**
 * 하위 행 예상 시간 (#157) — AI 쪼개기가 저장한 `estimated_minutes`를 **읽기 전용 텍스트**로만
 * 보여준다(D3: 하위 행에는 편집 UI가 없다). 표기는 부모 카드 메타 행([TimeLabel])과 같은
 * [formatMinutes]를 쓰되, 하위 행이 한 단계 낮은 위계(체크 18dp · `body3` 제목)라 시계 글리프 없이
 * `caption1` 텍스트만 붙이고, 완료로 읽히는 행은 제목과 같은 방향으로 한 단계 더 뮤트한다(취소선은
 * 제목만 — 시간은 메타데이터라 긋지 않는다).
 *
 * 홈 카드([SubtaskRow])와 상세 시트(`TodoSheets.kt`의 `DetailSubtaskRow`)가 함께 쓴다 — 두 행이
 * 같은 값을 다르게 그리지 않도록.
 */
@Composable
internal fun SubtaskEstimateLabel(minutes: Int, done: Boolean) {
    val colors = UntangleTheme.colors
    Text(
        text = formatMinutes(minutes),
        style = UntangleTheme.typography.caption1,
        color = if (done) colors.label.assistive else colors.label.neutral,
        maxLines = 1,
    )
}
