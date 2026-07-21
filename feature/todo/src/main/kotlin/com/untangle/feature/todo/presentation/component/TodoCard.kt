package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleExpandVisibility
import com.untangle.core.designsystem.component.UntangleProgressBar
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.core.ui.component.priority
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo

// "One-off micro adjustment" sizes specific to the home card (Figma 201:10255). None maps cleanly
// onto a UntangleDimens slot (the card deliberately runs a tighter 24 check than the atom's 28).
private val CardCheckSize = 24.dp // leading priority-tinted check-circle / restore icon
private val MetaIconSize = 16.dp // checkboard / clock / chevron icon in the progress row
private val DotSize = 4.dp // separator dot between the time label and the checkboard/count
private val NextArrowSize = 12.dp // "다음 작업" ▸ arrow
private val MetaGroupGap = 10.dp // gap between the progress row and the "다음 작업" pill

/**
 * A single home card (spec §3, Figma 201:10255). Layout adapts to [Todo.status]:
 *  - ACTIVE  — a **leading priority-tinted check-circle** (ring; the ⚑ badge is gone — importance
 *    now reads off the circle's colour: High=red / Medium=yellow / Low=green =
 *    `colors.priority(importance).strong`) + a content column: title (+ an optional memo line), a
 *    progress row ("n분" + · + checkboard + "n/m" + bar + a ▽ chevron) when the parent has subtasks —
 *    or a lean time row otherwise — and a filled "다음 작업 ▸ {next}" pill. Tapping the progress row
 *    expands the inline subtask list (which replaces the pill); a body tap opens the edit/detail
 *    sheet (#116 C-1).
 *  - DONE    — filled priority-tinted check + muted/strikethrough title; unchecking restores it.
 *  - ARCHIVED — muted title + a trailing ↻ restore hint; tapping the card restores it.
 *
 * The progress/time/next content sits **inside the content column** (indented under the title, to
 * the right of the check) rather than spanning the full card width — matching the design.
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
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val done = todo.status == TaskStatus.DONE
    val archived = todo.status == TaskStatus.ARCHIVED

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        ) {
            // Priority = the leading check-circle's colour (Figma 201:10255 — ⚑ badge dropped).
            if (!archived && onToggle != null) {
                UntangleCheckbox(
                    checked = done,
                    onToggle = onToggle,
                    size = CardCheckSize,
                    color = colors.priority(todo.importance).strong,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(dimens.space3),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(dimens.space1)) {
                    Text(
                        text = todo.title,
                        style = typography.subtitle1,
                        color = if (done || archived) colors.label.neutral else colors.label.strong,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    )
                    // §92: memo surfaced as a muted secondary line (2-line clamp), ACTIVE only.
                    if (!done && !archived) {
                        todo.memo?.takeIf { it.isNotBlank() }?.let { memo ->
                            Text(
                                text = memo,
                                style = typography.caption2,
                                color = colors.label.neutral,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // ACTIVE-only progress / time / next (완료·보관함 stay title-only). Progress + the
                // "다음 작업" title are derived in presentation from the child rows (#108).
                if (!done && !archived) {
                    val progress = todo.subtasks.progress()
                    val nextTitle = todo.subtasks.nextActiveTitle()
                    val hasProgress = progress != null
                    val hasTime = todo.estimatedMinutes != null
                    val hasNext = nextTitle != null && !expanded
                    val canExpand = todo.subtasks.isNotEmpty() && onToggleSubtask != null
                    if (hasProgress || hasTime || hasNext || canExpand) {
                        // Inter-block gaps are explicit Spacers (not spacedBy) so the collapsed
                        // subtask animation contributes no stray trailing gap.
                        Column {
                            when {
                                progress != null -> TodoProgressRow(
                                    progress = progress,
                                    estimatedMinutes = todo.estimatedMinutes,
                                    expanded = expanded,
                                    onToggleExpand = onToggleExpand,
                                )

                                hasTime -> TimeLabel(minutes = todo.estimatedMinutes!!)
                            }
                            // Collapsed "다음 작업 ▸" preview pill (only while collapsed).
                            if (hasNext) {
                                nextTitle?.let { next ->
                                    Spacer(Modifier.height(MetaGroupGap))
                                    NextTaskRow(next = next, onToggleExpand = onToggleExpand)
                                }
                            }
                            // #116 후속: the inline subtask list slides open/closed on expand (reusing
                            // the shared [UntangleExpandVisibility]). Its leading gap lives inside the
                            // animated content, so a collapsed card adds no extra spacing.
                            if (canExpand) {
                                // Expand animates (slide down); collapse is instant (사용자 요청
                                // #116 후속 — no exit animation on the subtask list).
                                UntangleExpandVisibility(visible = expanded, animateCollapse = false) {
                                    Column {
                                        Spacer(Modifier.height(MetaGroupGap))
                                        TodoSubtaskList(
                                            subtasks = todo.subtasks,
                                            onToggleSubtask = onToggleSubtask!!,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Archived cards restore on tap — a trailing ↻ hint (no leading check).
            if (archived) {
                Icon(
                    imageVector = UntangleIcons.Refresh,
                    contentDescription = "복원",
                    tint = colors.label.neutral,
                    modifier = Modifier.size(CardCheckSize),
                )
            }
        }
    }
}

/**
 * The progress row (홈 삽입 카드 196:23317): a "n분" time label + a · separator dot + a checkboard
 * icon + "n/m" + the progress bar + a trailing ▽ disclosure chevron. Time leads (with the dot only
 * drawn when there IS a time), then the checkboard/count, then the bar. The whole row is the
 * inline-expand toggle when [onToggleExpand] is non-null (a comfortably large target); the chevron
 * only renders in that case and mirrors the state, rotating 180° on [expanded] (§4-B ②).
 */
@Composable
private fun TodoProgressRow(
    progress: SubtaskProgress,
    estimatedMinutes: Int?,
    expanded: Boolean,
    onToggleExpand: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "progressChevron",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space2),
        modifier = Modifier
            .fillMaxWidth()
            .optionalPressClickable(onToggleExpand),
    ) {
        // Figma 홈 삽입 카드 196:23317: [시계 n분] · [체크보드][n/m] [bar] [▽]
        estimatedMinutes?.let { minutes ->
            TimeLabel(minutes = minutes)
            Dot()
        }
        Icon(
            imageVector = UntangleIcons.Checkboard,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(MetaIconSize),
        )
        Text(
            text = "${progress.done}/${progress.total}",
            style = typography.caption2,
            color = colors.label.alternative,
        )
        UntangleProgressBar(
            progress = progress.fraction,
            modifier = Modifier
                .weight(1f)
                .height(dimens.progressTrack),
        )
        if (onToggleExpand != null) {
            Icon(
                imageVector = UntangleIcons.ArrowDown,
                contentDescription = if (expanded) "하위 작업 접기" else "하위 작업 펼치기",
                tint = colors.label.alternative,
                modifier = Modifier
                    .size(MetaIconSize)
                    .rotate(chevronRotation),
            )
        }
    }
}

/** A tiny separator dot (Figma 196:23317) between the time label and the checkboard/count. */
@Composable
private fun Dot() {
    Box(
        modifier = Modifier
            .size(DotSize)
            .background(UntangleTheme.colors.label.assistive, CircleShape),
    )
}

/** A clock icon + "n분" label (Figma 201:10263), muted. Reused for the no-subtask lean row. */
@Composable
private fun TimeLabel(minutes: Int) {
    val colors = UntangleTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
    ) {
        Icon(
            imageVector = UntangleIcons.Time,
            contentDescription = null,
            tint = colors.label.alternative,
            modifier = Modifier.size(MetaIconSize),
        )
        Text(
            text = "${minutes}분",
            style = UntangleTheme.typography.caption2,
            color = colors.label.alternative,
        )
    }
}

/**
 * The filled "다음 작업 ▸ {next}" pill (Figma 201:10277): a full-width gray row (`background.gray`,
 * `shapes.xs` r5) with the label, a ▸ arrow and the first active subtask title. Tapping anywhere on
 * the row fires [onToggleExpand] — the same expand affordance as the progress row — which reveals
 * the inline subtask list (this pill hides while expanded). The disclosure chevron now lives on the
 * progress row (홈 삽입 카드 196:23317), so this row no longer carries its own.
 */
@Composable
private fun NextTaskRow(
    next: String,
    onToggleExpand: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space1),
        modifier = Modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.xs)
            .optionalPressClickable(onToggleExpand)
            .background(colors.background.gray)
            .padding(horizontal = dimens.space3, vertical = dimens.space2),
    ) {
        Text(
            text = "다음 작업",
            style = typography.caption2,
            color = colors.label.neutral,
        )
        Icon(
            imageVector = UntangleIcons.ArrowRight,
            contentDescription = null,
            tint = colors.label.neutral,
            modifier = Modifier.size(NextArrowSize),
        )
        Text(
            text = next,
            style = typography.body3,
            color = colors.label.normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * §4-B ② inline subtask list — real rows, real toggles. The shared core:ui [UntangleCheckRow] IS
 * this shape (leading check + title), the same component the edit sheet's 하위 작업 section reuses.
 */
@Composable
private fun TodoSubtaskList(
    subtasks: List<Subtask>,
    onToggleSubtask: (Subtask) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1)) {
        subtasks.forEach { subtask ->
            SubtaskRow(subtask = subtask, onToggle = { onToggleSubtask(subtask) })
        }
    }
}

/**
 * Applies [pressScaleClickable] only when [onClick] is non-null — the cleaner replacement for the
 * `.then(if (…) Modifier.pressScaleClickable(…) else Modifier)` idiom (structurally identical: the
 * composable clickable is still only wired in the non-null branch).
 */
@Composable
private fun Modifier.optionalPressClickable(onClick: (() -> Unit)?): Modifier =
    if (onClick != null) this.pressScaleClickable(onClick = onClick) else this

/**
 * One subtask row (§4-B ② inline expand + ③ edit sheet의 하위 작업 목록 — same component in both):
 * the shared core:ui [UntangleCheckRow] with the done look expressed via textStyle (its contract).
 */
@Composable
internal fun SubtaskRow(
    subtask: Subtask,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val typography = UntangleTheme.typography
    val colors = UntangleTheme.colors
    UntangleCheckRow(
        text = subtask.title,
        checked = subtask.isDone,
        onToggle = onToggle,
        checkSize = 24.dp,
        textStyle = if (subtask.isDone) {
            typography.body4.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
        } else {
            typography.body4
        },
        modifier = modifier,
    )
}
