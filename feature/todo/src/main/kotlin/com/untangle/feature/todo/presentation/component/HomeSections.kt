package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.presentation.TODO_ITEM_TEST_TAG
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Header: "할 일" (display1) on the left, and a rounded action pill on the right holding the
 * overflow (⋯) button — its dropdown menu offers 우선순위 자동 분류 ("준비 중") / 설정 (navigates to
 * SettingsRoute, #91) — and the primary + circle that opens the manual-add sheet.
 */
@Composable
internal fun HomeHeader(
    isOverflowMenuOpen: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space5, bottom = dimens.space3),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "할 일",
            style = UntangleTheme.typography.display1,
            color = colors.label.strong,
        )

        Row(
            modifier = Modifier
                .clip(UntangleTheme.shapes.pill)
                .background(colors.background.darkgray)
                .border(dimens.hairline, colors.border, UntangleTheme.shapes.pill)
                .padding(dimens.space1),
            horizontalArrangement = Arrangement.spacedBy(dimens.space1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                UntangleIconButton(
                    icon = Icons.Filled.MoreHoriz,
                    onClick = { onIntent(TodoContract.Intent.OpenOverflowMenu) },
                    contentDescription = "더 보기",
                    style = UntangleIconButtonStyle.Plain,
                )
                OverflowMenu(expanded = isOverflowMenuOpen, onIntent = onIntent)
            }
            UntangleIconButton(
                icon = Icons.Filled.Add,
                onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
                contentDescription = "할 일 추가",
                style = UntangleIconButtonStyle.Solid,
            )
        }
    }
}

/** The header overflow dropdown: 우선순위 자동 분류 ("준비 중" snackbar) / 설정 (navigates, #91). */
@Composable
internal fun OverflowMenu(
    expanded: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { onIntent(TodoContract.Intent.CloseOverflowMenu) },
        modifier = Modifier.background(colors.background.basic),
    ) {
        DropdownMenuItem(
            text = { Text("우선순위 자동 분류", style = UntangleTheme.typography.body1, color = colors.label.strong) },
            onClick = { onIntent(TodoContract.Intent.AutoClassify) },
        )
        DropdownMenuItem(
            text = { Text("설정", style = UntangleTheme.typography.body1, color = colors.label.strong) },
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}

/** Builds the three home sections into the [androidx.compose.foundation.lazy.LazyColumn]. */
internal fun LazyListScope.homeSections(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    // 1) 할 일 (활성) — always shown; header carries the small + and a collapse chevron.
    item(key = "header-active") {
        SectionHeader(
            label = "할 일",
            count = state.active.size,
            expanded = state.activeExpanded,
            onToggle = { onIntent(TodoContract.Intent.ToggleActiveSection) },
            trailing = {
                UntangleIconButton(
                    icon = Icons.Filled.Add,
                    onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
                    contentDescription = "할 일 추가",
                    style = UntangleIconButtonStyle.Plain,
                    size = UntangleTheme.dimens.checkCircle,
                )
            },
        )
    }
    if (state.activeExpanded) {
        items(items = state.active, key = { "active-${it.id}" }) { todo ->
            TodoCard(
                todo = todo,
                onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                onLongPress = { onIntent(TodoContract.Intent.LongPress(todo)) },
                // #80 (iOS PR #34 back-feed): a single tap on an active card opens the same
                // {수정·보관·삭제} options sheet as a long-press — both gestures reuse the
                // LongPress intent. The inner check-circle / progress-row clickables consume their
                // own taps first, so this only fires on the card body. Long-press stays wired.
                onCardClick = { onIntent(TodoContract.Intent.LongPress(todo)) },
                expanded = todo.id in state.expandedIds,
                onToggleExpand = { onIntent(TodoContract.Intent.ToggleExpand(todo.id)) },
                onToggleSubtask = { subtask -> onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                modifier = Modifier
                    .padding(bottom = UntangleTheme.dimens.space2)
                    .testTag(TODO_ITEM_TEST_TAG),
            )
        }
    }

    // 2) 나중에 — collapsed secondary section; tapping a card restores it (REQ-ED-3).
    if (state.archived.isNotEmpty()) {
        item(key = "header-archived") {
            SectionHeader(
                label = "나중에",
                count = state.archived.size,
                expanded = state.archivedExpanded,
                onToggle = { onIntent(TodoContract.Intent.ToggleArchivedSection) },
                modifier = Modifier.padding(top = UntangleTheme.dimens.space5),
            )
        }
        if (state.archivedExpanded) {
            items(items = state.archived, key = { "archived-${it.id}" }) { todo ->
                TodoCard(
                    todo = todo,
                    onCardClick = { onIntent(TodoContract.Intent.RestoreArchived(todo)) },
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space2),
                )
            }
        }
    }

    // 3) 완료 — collapsed secondary section; unchecking a card restores it (REQ-TD-3).
    if (state.done.isNotEmpty()) {
        item(key = "header-done") {
            SectionHeader(
                label = "완료",
                count = state.done.size,
                expanded = state.doneExpanded,
                onToggle = { onIntent(TodoContract.Intent.ToggleDoneSection) },
                modifier = Modifier.padding(top = UntangleTheme.dimens.space5),
            )
        }
        if (state.doneExpanded) {
            items(items = state.done, key = { "done-${it.id}" }) { todo ->
                TodoCard(
                    todo = todo,
                    onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space2),
                )
            }
        }
    }
}

/**
 * Section header row: a leading collapse chevron, the label + count, and an optional [trailing]
 * slot (the active section's small +). Tapping anywhere on the row toggles collapse. Muted
 * (label.neutral) to keep the sections calm.
 */
@Composable
internal fun SectionHeader(
    label: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onToggle)
            .padding(vertical = UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
    ) {
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "접기" else "펼치기",
            tint = colors.label.neutral,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = UntangleTheme.typography.subtitle2,
            color = colors.label.neutral,
        )
        Text(
            text = "($count)",
            style = UntangleTheme.typography.subtitle2,
            color = colors.label.neutral,
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}
