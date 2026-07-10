package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleProgressBar
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.SubtaskProgress
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo

// "One-off micro adjustment" dimensions specific to the compact home card (§4-B ①). Named here
// rather than left as bare literals; none maps cleanly onto a UntangleDimens slot (checkCircle=28,
// while the card deliberately uses a tighter 24 for its compact density).
private val CardCheckSize = 24.dp // compact check-circle / restore icon
private val ChevronSize = 16.dp // progress-row expand chevron
private val ProgressTrackHeight = 4.dp // §4-B ① track 6→4 (clamps the atom's internal 6dp)

/**
 * A single home card (spec §3, §4-B ① compact density, §4-C ① re-composition). Layout adapts to
 * [Todo.status]:
 *  - ACTIVE  — title (+ an ultra-compact "5분" time caption + an optional memo line directly
 *    beneath, when set) + a check-circle **tinted by importance** (ring unchecked / fill checked =
 *    `colors.priority`); a progress bar + "n/m" + a REAL chevron button (§4-B ②) when the parent
 *    has subtasks — tapping the progress row expands the inline subtask list below (chevron rotates
 *    180°), where each row's check toggles for real. Long-press opens the options sheet; a body tap
 *    reuses the same options sheet (#80).
 *  - DONE    — muted/strikethrough title + importance-tinted filled check; unchecking restores it.
 *  - ARCHIVED — muted title + restore hint; tapping the card restores it.
 *
 * §4-C ①: the leading icon circle and the "높음 · n분" meta row are **removed** — importance now
 * lives on the check-circle colour, and the estimate on the compact caption. No overdue/late/
 * warning affordances anywhere (REQ-TD-7). The status-dependent trailing control, the progress row
 * and the inline subtask list are extracted into the sibling sub-composables below.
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
    // #99: importance is carried by the ⚑ badge in the meta row (High=red / Medium=yellow /
    // Low=green — `colors.priority(level)` family); the check-circle is neutral again.
    val level = todo.importance.toPriorityLevel()

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
        // §4-B ① compact: the atom's default padding (14h/13v) sits inside the observed 12~14.
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        ) {
            // #99: title + a meta row (importance ⚑ badge + optional 예상 시간) + an optional memo
            // line, ACTIVE only (완료/보관함 stay minimal). No leading icon circle.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = todo.title,
                    style = typography.subtitle1,
                    color = if (done || archived) colors.label.neutral else colors.label.strong,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (!done && !archived) {
                    Spacer(Modifier.height(dimens.space1))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                    ) {
                        // 우선순위 배지 (#99): ⚑ + 높음/중간/낮음, tinted per importance level
                        // (High=red / Medium=yellow / Low=green — colors.priority family).
                        UntangleBadge(
                            text = level.defaultBadgeLabel(),
                            leadingIcon = UntangleIcons.Flag,
                            backgroundColor = colors.priority(level).light,
                            contentColor = colors.priority(level).strong,
                        )
                        todo.estimatedMinutes?.let { minutes ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(dimens.space1),
                            ) {
                                Icon(
                                    imageVector = UntangleIcons.Time,
                                    contentDescription = null,
                                    tint = colors.label.neutral,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "${minutes}분",
                                    style = typography.caption2,
                                    color = colors.label.neutral,
                                )
                            }
                        }
                    }
                    // §92: memo surfaced as a muted secondary line (2-line clamp).
                    todo.memo?.takeIf { it.isNotBlank() }?.let { memo ->
                        Spacer(Modifier.height(dimens.space1))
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
            TodoCardTrailing(
                archived = archived,
                done = done,
                onToggle = onToggle,
            )
        }

        // ACTIVE-only progress + inline subtasks (완료/보관함 stay minimal).
        if (!done && !archived) {
            todo.subtaskProgress?.let { progress ->
                Spacer(Modifier.height(dimens.space2))
                TodoProgressRow(
                    progress = progress,
                    expanded = expanded,
                    onToggleExpand = onToggleExpand,
                )
                if (!expanded) {
                    todo.nextStep?.let { next ->
                        Spacer(Modifier.height(dimens.space2))
                        Text(
                            text = "다음 작업 · $next",
                            style = typography.caption1,
                            color = colors.label.neutral,
                        )
                    }
                }
            }

            if (expanded && todo.subtasks.isNotEmpty() && onToggleSubtask != null) {
                Spacer(Modifier.height(dimens.space2))
                TodoSubtaskList(subtasks = todo.subtasks, onToggleSubtask = onToggleSubtask)
            }
        }
    }
}

/**
 * The card's status-dependent trailing control: a restore hint (archived) or a neutral round
 * check-circle (#99 — importance now reads off the ⚑ badge, so the check is the plain
 * Btn/Checkbox_r rather than importance-tinted). Renders nothing when the card is neither archived
 * nor toggle-able.
 */
@Composable
private fun TodoCardTrailing(
    archived: Boolean,
    done: Boolean,
    onToggle: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    when {
        archived -> Icon(
            imageVector = UntangleIcons.Refresh,
            contentDescription = "복원",
            tint = colors.label.neutral,
            modifier = Modifier.size(CardCheckSize),
        )

        onToggle != null -> UntangleCheckbox(
            checked = done,
            onToggle = onToggle,
            size = CardCheckSize,
        )
    }
}

/**
 * The progress row (§4-B ②): a progress bar + "n/m" + a chevron that rotates 180° when [expanded].
 * The whole row is the expand toggle when [onToggleExpand] is non-null (a comfortably large target
 * — the chevron alone would be a ~16dp tap island).
 */
@Composable
private fun TodoProgressRow(
    progress: SubtaskProgress,
    expanded: Boolean,
    onToggleExpand: (() -> Unit)?,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "subtaskChevron",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimens.space2),
        modifier = Modifier
            .fillMaxWidth()
            .optionalPressClickable(onToggleExpand),
    ) {
        UntangleProgressBar(
            progress = progress.fraction,
            // §4-B ① track 6→4: the outer height constraint clamps the atom's internal 6dp
            // (progressTrack) — plain `height` cannot exceed incoming constraints, so no core
            // change is needed for this density tweak.
            modifier = Modifier
                .weight(1f)
                .height(ProgressTrackHeight),
        )
        Text(
            text = "${progress.done}/${progress.total}",
            style = typography.caption1,
            color = colors.label.neutral,
        )
        Icon(
            imageVector = UntangleIcons.ArrowDown,
            contentDescription = if (expanded) "하위 작업 접기" else "하위 작업 펼치기",
            tint = colors.label.neutral,
            modifier = Modifier
                .size(ChevronSize)
                .rotate(chevronRotation),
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
        textStyle = if (subtask.isDone) {
            typography.body4.copy(color = colors.label.neutral, textDecoration = TextDecoration.LineThrough)
        } else {
            typography.body4
        },
        modifier = modifier,
    )
}
