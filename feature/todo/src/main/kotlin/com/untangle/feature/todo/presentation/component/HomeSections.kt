package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleExpandVisibility
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.HomeSection
import com.untangle.feature.todo.presentation.TODO_ITEM_TEST_TAG
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Home header (#99): the static "할 일" title on the left, and — on the right — the two 44×44
 * rounded-square action buttons from the Figma [Home] frames: a lavender [+] (opens the manual-add
 * sheet) and a borderless low-contrast [≡] hamburger whose dropdown offers {보관함, 설정} (설정
 * navigates to SettingsRoute, #91).
 */
@Composable
internal fun HomeHeader(
    isMenuOpen: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = dimens.gutter, end = dimens.gutter, top = dimens.space5, bottom = dimens.space3),
        horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "할 일",
            style = UntangleTheme.typography.title1,
            color = colors.label.strong,
            modifier = Modifier.weight(1f),
        )

        // [+] — lavender rounded-square (Figma Btn 174:5371): background.lightViolet + primary glyph.
        HeaderActionButton(
            icon = UntangleIcons.Plus,
            contentDescription = "할 일 추가",
            background = colors.background.lightViolet,
            contentColor = colors.primary.normal,
            onClick = { onIntent(TodoContract.Intent.OpenAddSheet) },
        )

        // [≡] — borderless white rounded-square (Figma Btn 174:5372): background.basic + a
        // low-contrast assistive glyph, anchoring the {보관함, 설정} dropdown.
        Box {
            HeaderActionButton(
                icon = UntangleIcons.Menu,
                contentDescription = "메뉴",
                background = colors.background.basic,
                contentColor = colors.label.assistive,
                onClick = { onIntent(TodoContract.Intent.OpenMenu) },
            )
            HamburgerMenu(expanded = isMenuOpen, onIntent = onIntent)
        }
    }
}

/**
 * One 44×44 rounded-square (`shapes.sm` r10) header action button (#99 Btn/Icon). The [background]
 * fill, glyph [contentColor] and optional [borderColor] hairline are call-site driven so the same
 * shape renders both the lavender [+] and the white bordered [≡]. Not the shared
 * [com.untangle.core.designsystem.component.UntangleIconButton] Box variant because that is fixed
 * white — the [+] needs the lavender fill from the design.
 */
@Composable
private fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    background: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    val shape = UntangleTheme.shapes.sm
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .pressScaleClickable(onClick = onClick)
            .clip(shape)
            .background(background)
            .then(
                if (borderColor != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, borderColor, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** The header hamburger dropdown (#99): 보관함 → the archive page, 설정 → the settings page (SettingsRoute, #91). */
@Composable
internal fun HamburgerMenu(
    expanded: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { onIntent(TodoContract.Intent.CloseMenu) },
        shape = UntangleTheme.shapes.card,
        containerColor = colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        DropdownMenuItem(
            text = { Text("보관함", style = typography.body1, color = colors.label.strong) },
            leadingIcon = {
                Icon(UntangleIcons.Box, contentDescription = null, tint = colors.label.normal, modifier = Modifier.size(20.dp))
            },
            onClick = { onIntent(TodoContract.Intent.OpenArchive) },
        )
        DropdownMenuItem(
            text = { Text("설정", style = typography.body1, color = colors.label.strong) },
            leadingIcon = {
                Icon(UntangleIcons.Setting, contentDescription = null, tint = colors.label.normal, modifier = Modifier.size(20.dp))
            },
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}

/**
 * Builds the four home sections into the [androidx.compose.foundation.lazy.LazyColumn] (#99):
 * the active list bucketed by importance into 지금 / 이어서 / 나중에 할 일, then the collapsed 완료
 * section. Each section is rendered only when its bucket is non-empty (no empty "(0)" headers).
 * "지금 할 일" is expanded by default; the rest collapse (see [TodoContract.State.expandedSections]).
 */
internal fun LazyListScope.homeSections(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    importanceSection(state, onIntent, HomeSection.NOW, "지금 할 일", state.now)
    importanceSection(state, onIntent, HomeSection.NEXT, "이어서 할 일", state.next)
    importanceSection(state, onIntent, HomeSection.LATER, "나중에 할 일", state.later)
    doneSection(state, onIntent)
}

/**
 * One importance section (지금 / 이어서 / 나중에 할 일). The active cards keep their full behaviour:
 * check-toggle, a body tap → the edit/detail sheet (#116 C-1), inline subtask expand (§4-B ②).
 */
private fun LazyListScope.importanceSection(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    section: HomeSection,
    label: String,
    todos: List<Todo>,
) {
    if (todos.isEmpty()) return
    val expanded = section in state.expandedSections
    item(key = "header-${section.name}") {
        SectionHeader(
            label = label,
            count = todos.size,
            expanded = expanded,
            onToggle = { onIntent(TodoContract.Intent.ToggleSection(section)) },
        )
    }
    // #116: the cards live inside a single body item wrapped in [UntangleExpandVisibility] so the
    // whole group slides down/up together (vertical expand/shrink) instead of the per-card fade the
    // old `items { animateItem() }` produced. Home-scale buckets (a handful per importance) make one
    // grouped item a safe trade-off for the group-level expand animation.
    item(key = "body-${section.name}") {
        UntangleExpandVisibility(visible = expanded) {
            Column {
                todos.forEach { todo ->
                    TodoCard(
                        todo = todo,
                        onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                        // #116 C-1: a tap on the active card body opens the edit/detail sheet directly
                        // (the options sheet is gone — 나중으로/삭제 live in that sheet's ⋯ menu). The inner
                        // check-circle / progress-row clickables consume their own taps first.
                        onCardClick = { onIntent(TodoContract.Intent.EditTodo(todo.id)) },
                        expanded = todo.id in state.expandedIds,
                        onToggleExpand = { onIntent(TodoContract.Intent.ToggleExpand(todo.id)) },
                        onToggleSubtask = { subtask -> onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                        modifier = Modifier
                            .padding(bottom = UntangleTheme.dimens.space2)
                            .testTag(TODO_ITEM_TEST_TAG),
                    )
                }
            }
        }
    }
}

/** The collapsed "완료" section — unchecking a card restores it (REQ-TD-3). Kept on home (#99). */
private fun LazyListScope.doneSection(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    if (state.done.isEmpty()) return
    val expanded = HomeSection.DONE in state.expandedSections
    item(key = "header-${HomeSection.DONE.name}") {
        SectionHeader(
            label = "완료",
            count = state.done.size,
            expanded = expanded,
            onToggle = { onIntent(TodoContract.Intent.ToggleSection(HomeSection.DONE)) },
            modifier = Modifier.padding(top = UntangleTheme.dimens.space5),
        )
    }
    item(key = "body-${HomeSection.DONE.name}") {
        UntangleExpandVisibility(visible = expanded) {
            Column {
                state.done.forEach { todo ->
                    TodoCard(
                        todo = todo,
                        onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                        modifier = Modifier.padding(bottom = UntangleTheme.dimens.space2),
                    )
                }
            }
        }
    }
}

/**
 * Section header row (#99): a leading disclosure chevron (down when expanded, up when collapsed —
 * open points down, matching the Figma frames) + the label + count. Tapping anywhere toggles
 * collapse. The old trailing "+" slot is gone — adding a todo now lives in the app header.
 */
@Composable
internal fun SectionHeader(
    label: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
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
            imageVector = if (expanded) UntangleIcons.ArrowDown else UntangleIcons.ArrowUp,
            contentDescription = if (expanded) "접기" else "펼치기",
            tint = colors.label.neutral,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "$label ($count)",
            style = UntangleTheme.typography.subtitle1,
            color = colors.label.neutral,
        )
    }
}
