package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleProgressBar
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo

/**
 * A single home card (spec §3, §4-B ① compact density, §4-C ① re-composition). Layout adapts to
 * [Todo.status]:
 *  - ACTIVE  — title (+ an ultra-compact "5분" time caption directly beneath, when set) + a 24dp
 *    check-circle **tinted by importance** (ring unchecked / fill checked = `colors.priority`);
 *    a progress bar + "n/m" + a REAL chevron button (§4-B ②) when the parent has subtasks —
 *    tapping the progress row expands the inline subtask list below (chevron rotates 180°),
 *    where each row's check toggles for real. Long-press opens the options sheet; the card body
 *    itself is not tappable yet (detail screen is a follow-up).
 *  - DONE    — muted/strikethrough title + importance-tinted filled check; unchecking restores it.
 *  - ARCHIVED — muted title + restore hint; tapping the card restores it.
 *
 * §4-C ①: the leading icon circle and the "높음 · n분" meta row are **removed** — importance now
 * lives on the check-circle colour, and the estimate on the compact caption. No overdue/late/
 * warning affordances anywhere (REQ-TD-7).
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
    // §4-C ①: importance is carried by the check-circle colour (ring unchecked / fill checked),
    // the `colors.priority(level)` family — no separate badge. Low keeps its Gray400 slot so it
    // still reads distinct from the neutral default check.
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
            // §4-C ①: title + an optional ultra-compact time caption ("5분", caption2·inkSoft),
            // ACTIVE only (완료/보관함 stay minimal). No leading icon circle.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = todo.title,
                    style = typography.subtitle1,
                    color = if (done || archived) colors.doneText else colors.ink,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (!done && !archived) {
                    todo.estimatedMinutes?.let { minutes ->
                        Text(
                            text = "${minutes}분",
                            style = typography.caption2,
                            color = colors.inkSoft,
                        )
                    }
                }
            }
            when {
                archived -> Icon(
                    imageVector = Icons.Filled.Unarchive,
                    contentDescription = "복원",
                    tint = colors.inkSoft,
                    // One-off micro adjustment: 24dp, matching the compact check (§4-B ①).
                    modifier = Modifier.size(24.dp),
                )

                // §4-C ①: 24dp check tinted by importance (ring/fill = priority colour).
                onToggle != null -> UntangleCheckbox(
                    checked = done,
                    onToggle = onToggle,
                    size = 24.dp,
                    color = colors.priority(level).leftBorder,
                )
            }
        }

        // ACTIVE-only progress + inline subtasks (완료/보관함 stay minimal).
        if (!done && !archived) {
            todo.subtaskProgress?.let { progress ->
                val chevronRotation by animateFloatAsState(
                    targetValue = if (expanded) 180f else 0f,
                    label = "subtaskChevron",
                )
                Spacer(Modifier.height(dimens.space2))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                    // §4-B ②: the whole progress row is the expand toggle (a comfortably large
                    // target — the chevron alone would be a ~16dp tap island).
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (onToggleExpand != null) {
                                Modifier.pressScaleClickable(onClick = onToggleExpand)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    UntangleProgressBar(
                        progress = progress.fraction,
                        // §4-B ① track 6→4: the outer height constraint clamps the atom's
                        // internal 6dp (progressTrack) — plain `height` cannot exceed incoming
                        // constraints, so no core change is needed for this density tweak.
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp),
                    )
                    Text(
                        text = "${progress.done}/${progress.total}",
                        style = typography.caption1,
                        color = colors.inkSoft,
                    )
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "하위 작업 접기" else "하위 작업 펼치기",
                        tint = colors.inkSoft,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(chevronRotation),
                    )
                }
                if (!expanded) {
                    todo.nextStep?.let { next ->
                        Spacer(Modifier.height(dimens.space2))
                        Text(
                            text = "↳ 다음: $next",
                            style = typography.caption1,
                            color = colors.inkSoft,
                        )
                    }
                }
            }

            // §4-B ② inline subtask list — real rows, real toggles; the shared UntangleCheckRow
            // (core:ui) IS this shape (leading check + title), reversing the TEA-295 no-consumer
            // call which was about the home card's row 1 (trailing check), not these rows.
            if (expanded && todo.subtasks.isNotEmpty() && onToggleSubtask != null) {
                Spacer(Modifier.height(dimens.space2))
                Column(verticalArrangement = Arrangement.spacedBy(dimens.space1)) {
                    todo.subtasks.forEach { subtask ->
                        SubtaskRow(subtask = subtask, onToggle = { onToggleSubtask(subtask) })
                    }
                }
            }
        }
    }
}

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
            typography.body4.copy(color = colors.doneText, textDecoration = TextDecoration.LineThrough)
        } else {
            typography.body4
        },
        modifier = modifier,
    )
}
