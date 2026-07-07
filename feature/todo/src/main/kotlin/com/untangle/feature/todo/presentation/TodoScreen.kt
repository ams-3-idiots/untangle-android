package com.untangle.feature.todo.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleProgressBar
import com.untangle.core.designsystem.component.UntangleTextField
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleCheckRow
import com.untangle.core.ui.component.UntangleInputBar
import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo

/**
 * UiAutomator tags for the Baseline Profile / Macrobenchmark journey (found via single-arg
 * `By.res(tag)` — the app root sets `testTagsAsResourceId`, so the raw tag string *is* the
 * resource name). :baselineprofile is a com.android.test module that cannot depend on any
 * project module, so `BaselineProfileGenerator.kt` keeps hardcoded copies of these strings —
 * keep them in sync when renaming [TEA-252].
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"
internal const val CHAT_FAB_TEST_TAG = "chat_fab"

/**
 * Stateless "할 일"(홈) screen (TEA-295). Renders purely from [state] and hoists every user input
 * through [onIntent]. Paper background, a header (display1 title + action pill), three sections
 * (활성 "할 일" / collapsed "완료" / collapsed "보관함") of [TodoCard]s, the primary AI FAB, and —
 * on demand — the manual-add sheet and the long-press options sheet. Stays `internal` (vertical
 * slice).
 */
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    // Jank instrumentation [TEA-251]: attribute frames produced while the home list is
    // scrolling to the "todo:list" state (drives scroll-segment flushes in the reporter).
    val listState = rememberLazyListState()
    TrackScrollJank(scrollableState = listState, stateName = "todo:list")

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            HomeHeader(
                isOverflowMenuOpen = state.isOverflowMenuOpen,
                onIntent = onIntent,
            )

            if (state.isEmpty && !state.isLoading) {
                EmptyState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag(TODAY_LIST_TEST_TAG),
                    contentPadding = PaddingValues(
                        start = dimens.gutter,
                        end = dimens.gutter,
                        top = dimens.space2,
                        bottom = 96.dp, // room for the FAB
                    ),
                ) {
                    homeSections(state = state, onIntent = onIntent)
                }
            }
        }

        UntangleIconButton(
            icon = Icons.Filled.AutoAwesome,
            onClick = { onIntent(TodoContract.Intent.OpenChatFab) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = dimens.gutter, bottom = dimens.space7)
                // Periwinkle glow: the glow shadow is a call-site concern — the IconButton
                // primitive has none (TEA-293).
                .shadow(
                    elevation = dimens.fabElevation,
                    shape = CircleShape,
                    spotColor = colors.primary,
                    ambientColor = colors.primary,
                )
                .testTag(CHAT_FAB_TEST_TAG),
            contentDescription = "AI 코플래너 열기",
            style = UntangleIconButtonStyle.Solid,
            size = dimens.fabSize,
        )
    }

    if (state.isAddSheetOpen) {
        AddTodoSheet(
            onSubmit = { title, importance, minutes ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, importance, minutes))
            },
            onMore = { title, importance, minutes ->
                onIntent(TodoContract.Intent.AddThenEdit(title, importance, minutes))
            },
            onDismiss = { onIntent(TodoContract.Intent.CloseAddSheet) },
        )
    }

    state.optionsTarget?.let { target ->
        TodoOptionsSheet(target = target, onIntent = onIntent)
    }

    // Edit sheet (§4-B ③): rendered from the LIVE resolved target — Room re-emissions keep the
    // subtask list / check states fresh while the sheet is open, and a deleted target simply
    // stops rendering (the derived editTarget goes null).
    state.editTarget?.let { target ->
        EditTodoSheet(target = target, onIntent = onIntent)
    }
}

/**
 * Header: "할 일" (display1) on the left, and a rounded action pill on the right holding the
 * overflow (⋯) button — its dropdown menu offers 우선순위 자동 분류 / 설정 ("준비 중") — and the
 * primary + circle that opens the manual-add sheet.
 */
@Composable
private fun HomeHeader(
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
            color = colors.ink,
        )

        Row(
            modifier = Modifier
                .clip(UntangleTheme.shapes.pill)
                .background(colors.paperSunk)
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

/** The header overflow dropdown: 우선순위 자동 분류 / 설정 — both surface a "준비 중" snackbar. */
@Composable
private fun OverflowMenu(
    expanded: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { onIntent(TodoContract.Intent.CloseOverflowMenu) },
        modifier = Modifier.background(colors.white),
    ) {
        DropdownMenuItem(
            text = { Text("우선순위 자동 분류", style = UntangleTheme.typography.body1, color = colors.ink) },
            onClick = { onIntent(TodoContract.Intent.AutoClassify) },
        )
        DropdownMenuItem(
            text = { Text("설정", style = UntangleTheme.typography.body1, color = colors.ink) },
            onClick = { onIntent(TodoContract.Intent.OpenSettings) },
        )
    }
}

/** Builds the three home sections into the [LazyColumn]. */
private fun LazyListScope.homeSections(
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
                expanded = todo.id in state.expandedIds,
                onToggleExpand = { onIntent(TodoContract.Intent.ToggleExpand(todo.id)) },
                onToggleSubtask = { subtask -> onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                modifier = Modifier
                    .padding(bottom = UntangleTheme.dimens.space2)
                    .testTag(TODO_ITEM_TEST_TAG),
            )
        }
    }

    // 2) 완료 — collapsed secondary section; unchecking a card restores it (REQ-TD-3).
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

    // 3) 보관함 — collapsed secondary section; tapping a card restores it (REQ-ED-3).
    if (state.archived.isNotEmpty()) {
        item(key = "header-archived") {
            SectionHeader(
                label = "보관함",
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
}

/**
 * Section header row: a leading collapse chevron, the label + count, and an optional [trailing]
 * slot (the active section's small +). Tapping anywhere on the row toggles collapse. Muted
 * (inkSoft) to keep the sections calm.
 */
@Composable
private fun SectionHeader(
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
            tint = colors.inkSoft,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = UntangleTheme.typography.subtitle2,
            color = colors.inkSoft,
        )
        Text(
            text = "($count)",
            style = UntangleTheme.typography.subtitle2,
            color = colors.inkSoft,
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}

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
private fun TodoCard(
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
private fun SubtaskRow(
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

/** One [사진4]-dropdown option: a value, its label, a leading glyph, and an optional glyph tint. */
private class PickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector,
    val iconTint: Color? = null,
)

/**
 * The [사진4]-style attribute dropdown (§4-C ②③ — shared by the edit + add sheets): a white,
 * rounded [DropdownMenu] whose rows are `icon + label + a trailing ✓ when current`. Anchored by
 * the [Box] the caller wraps around its picker chip.
 */
@Composable
private fun <T> AttributeDropdownMenu(
    expanded: Boolean,
    options: List<PickerOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(colors.white),
    ) {
        options.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.label, style = UntangleTheme.typography.body1, color = colors.ink) },
                leadingIcon = {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = option.iconTint ?: colors.inkSoft,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (option.value == selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "선택됨",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                onClick = {
                    onSelect(option.value)
                    onDismiss()
                },
            )
        }
    }
}

/**
 * 우선순위 picker chip (§4-C ②③): tapping opens the [사진4] dropdown 높음/중간/낮음, each with its
 * priority-coloured flag. When [reflectValue] the picked level shows in the chip label (add sheet);
 * otherwise the chip stays "우선순위" (edit sheet — the current value is the dropdown's ✓).
 */
@Composable
private fun ImportancePickerChip(
    importance: Importance?,
    reflectValue: Boolean,
    onSelect: (Importance) -> Unit,
) {
    val colors = UntangleTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = if (reflectValue && importance != null) {
        importance.toPriorityLevel().defaultBadgeLabel()
    } else {
        "우선순위"
    }
    Box {
        UntangleChip(
            text = label,
            leadingIcon = Icons.Filled.Flag,
            onClick = { open = true },
            style = UntangleChipStyle.Neutral,
        )
        AttributeDropdownMenu(
            expanded = open,
            options = Importance.entries.map { level ->
                val pl = level.toPriorityLevel()
                PickerOption(level, pl.defaultBadgeLabel(), Icons.Filled.Flag, colors.priority(pl).leftBorder)
            },
            selected = importance,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/**
 * 걸리는 시간 picker chip (§4-C ②③): tapping opens the [사진4] dropdown 5분/15분/30분/1시간 (+ 없음
 * to clear). When [reflectValue] the picked estimate shows in the chip label (add sheet); otherwise
 * the chip stays "걸리는 시간" (edit sheet).
 */
@Composable
private fun EstimatePickerChip(
    minutes: Int?,
    reflectValue: Boolean,
    onSelect: (Int?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val label = if (reflectValue && minutes != null) estimateLabel(minutes) else "걸리는 시간"
    Box {
        UntangleChip(
            text = label,
            leadingIcon = Icons.Filled.Schedule,
            onClick = { open = true },
            style = UntangleChipStyle.Neutral,
        )
        AttributeDropdownMenu(
            expanded = open,
            options = ESTIMATE_PRESETS.map { m ->
                PickerOption<Int?>(m, estimateLabel(m), Icons.Filled.Schedule)
            } + PickerOption<Int?>(null, "없음", Icons.Filled.Schedule),
            selected = minutes,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

/** Human estimate label — 60의 배수는 "N시간", 그 외 "N분" (§4-C ②③ chip/dropdown). */
private fun estimateLabel(minutes: Int): String =
    if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60}시간" else "${minutes}분"

/**
 * Manual-add sheet (spec §4 + §4-C ③): title + the shared **controlled** [UntangleInputBar]
 * (core:ui, TEA-326) + a chip row [우선순위][걸리는 시간][⋯]. The title draft is hoisted **here**
 * (the input bar is consumed controlled — `value`/`onValueChange`) so the [⋯] chip can read it:
 * with a non-blank draft it inserts immediately (with the picked importance/estimate) and hands off
 * to that new todo's edit sheet ([onMore] → [TodoContract.Intent.AddThenEdit]); a blank draft is
 * ignored. The 우선순위/걸리는 시간 chips open the shared [사진4] dropdown; their picks are
 * sheet-local (`Importance?`/`Int?`, null = untouched → MEDIUM/none on submit). Send / IME inserts
 * immediately (§2, zero latency, [onSubmit]) and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddTodoSheet(
    onSubmit: (title: String, importance: Importance, minutes: Int?) -> Unit,
    onMore: (title: String, importance: Importance, minutes: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var titleDraft by rememberSaveable { mutableStateOf("") }
    var importanceDraft by rememberSaveable { mutableStateOf<Importance?>(null) }
    var minutesDraft by rememberSaveable { mutableStateOf<Int?>(null) }

    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = "다음은 뭘 해야 할까요?",
            style = UntangleTheme.typography.title2,
            color = colors.ink,
        )
        Spacer(Modifier.height(dimens.space4))

        // Controlled consumption (TEA-326 확장, coordinator-approved): the sheet owns the draft so
        // [⋯] can read it; the caller clears on send (controlled mode does not auto-clear).
        UntangleInputBar(
            value = titleDraft,
            onValueChange = { titleDraft = it },
            onSend = { title ->
                onSubmit(title, importanceDraft ?: Importance.MEDIUM, minutesDraft)
                titleDraft = ""
            },
            placeholder = "할 일을 빠르게 적어보세요",
        )
        Spacer(Modifier.height(dimens.space3))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            ImportancePickerChip(
                importance = importanceDraft,
                reflectValue = true,
                onSelect = { importanceDraft = it },
            )
            EstimatePickerChip(
                minutes = minutesDraft,
                reflectValue = true,
                onSelect = { minutesDraft = it },
            )
            // [⋯] — insert the current draft immediately + hand off to its edit sheet (§4-C ③).
            // Blank draft is ignored (mirrors the input bar's blank-submit filter).
            UntangleChip(
                text = "⋯",
                onClick = {
                    val title = titleDraft.trim()
                    if (title.isNotEmpty()) {
                        onMore(title, importanceDraft ?: Importance.MEDIUM, minutesDraft)
                        titleDraft = ""
                    }
                },
                style = UntangleChipStyle.Neutral,
            )
        }
    }
}

/**
 * Long-press options sheet (spec §3 + §4-B ③): the todo title, then the three actions —
 * 수정 / 보관 / 삭제. 수정 hands off to the edit sheet ([EditTodoSheet]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodoOptionsSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseOptions) }) {
        Text(
            text = target.title,
            style = UntangleTheme.typography.title3,
            color = colors.ink,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))

        SheetOption(
            icon = Icons.Outlined.Edit,
            label = "수정",
            iconTint = colors.ink,
            textColor = colors.ink,
            onClick = { onIntent(TodoContract.Intent.EditTarget) },
        )
        SheetOption(
            icon = Icons.Filled.Archive,
            label = "보관함에 넣기",
            iconTint = colors.ink,
            textColor = colors.ink,
            onClick = { onIntent(TodoContract.Intent.ArchiveTarget) },
        )
        SheetOption(
            icon = Icons.Outlined.DeleteOutline,
            label = "삭제",
            iconTint = colors.danger,
            textColor = colors.danger,
            onClick = { onIntent(TodoContract.Intent.DeleteTarget) },
        )
    }
}

/**
 * Edit sheet (§4-B ③ + §4-C ② re-composition, [사진3]): handle + header actions (X close 40 /
 * ⋯ 40 with a {보관, 삭제} dropdown), an importance-tinted 28dp check + inline title editor
 * (title1 — the 24sp slot), an **always-visible inline 메모 field** (§4-C ② — the old [메모] chip
 * is removed), the chip row [⚑ 우선순위][⏰ 걸리는 시간] whose taps open the shared [사진4] dropdown
 * (immediate apply), the full-width lavender [할 일 쪼개기] button ("준비 중" until the AI path
 * exists), and the 하위 작업 section (same [SubtaskRow] as the card's inline expand + an add field
 * inserting immediately with `parentId`). The mockup's 미리 알림·태그 stay excluded — no such
 * fields in the §0.3 schema.
 *
 * Save model: **즉시 반영** (§2 zero-latency grammar) — every field change (title / memo / the two
 * dropdown picks) dispatches [TodoContract.Intent.UpdateDetails] with the sheet's full current
 * draft; X just closes. Drafts are sheet-local (`rememberSaveable` keyed by [target] id) so Room
 * re-emissions refresh the subtask list/check states without ever clobbering in-progress typing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditTodoSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography

    var titleDraft by rememberSaveable(target.id) { mutableStateOf(target.title) }
    var memoDraft by rememberSaveable(target.id) { mutableStateOf(target.memo.orEmpty()) }
    var importanceDraft by rememberSaveable(target.id) { mutableStateOf(target.importance) }
    var minutesDraft by rememberSaveable(target.id) { mutableStateOf(target.estimatedMinutes) }

    /**
     * 즉시 반영: push the whole current draft — partial UPDATE, status/raw/parentId preserved.
     * A blank title falls back to the last persisted [target.title] so clearing the field
     * mid-edit still lets the sibling fields (memo/importance/estimate) persist instead of the
     * whole update being vetoed and lost on close.
     */
    fun pushUpdate() = onIntent(
        TodoContract.Intent.UpdateDetails(
            id = target.id,
            title = titleDraft.ifBlank { target.title },
            memo = memoDraft,
            importance = importanceDraft,
            estimatedMinutes = minutesDraft,
        ),
    )

    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseEdit) }) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            // Header: X (close, edits are already saved) — ⋯ ({보관, 삭제} re-surfaced).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UntangleIconButton(
                    icon = Icons.Filled.Close,
                    onClick = { onIntent(TodoContract.Intent.CloseEdit) },
                    contentDescription = "닫기",
                    style = UntangleIconButtonStyle.Neutral,
                )
                Box {
                    var menuOpen by remember { mutableStateOf(false) }
                    UntangleIconButton(
                        icon = Icons.Filled.MoreHoriz,
                        onClick = { menuOpen = true },
                        contentDescription = "더 보기",
                        style = UntangleIconButtonStyle.Neutral,
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier.background(colors.white),
                    ) {
                        DropdownMenuItem(
                            text = { Text("보관함에 넣기", style = typography.body1, color = colors.ink) },
                            onClick = {
                                menuOpen = false
                                onIntent(TodoContract.Intent.ArchiveFromEdit)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("삭제", style = typography.body1, color = colors.danger) },
                            onClick = {
                                menuOpen = false
                                onIntent(TodoContract.Intent.DeleteFromEdit)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(dimens.space4))

            // Check 28 (§4-C ① — importance-tinted, reflecting the live draft) + inline title
            // editor (24sp — title1, the 시트/상세 타이틀 slot).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space3),
            ) {
                UntangleCheckbox(
                    checked = target.status == TaskStatus.DONE,
                    onToggle = { onIntent(TodoContract.Intent.ToggleDone(target)) },
                    color = colors.priority(importanceDraft.toPriorityLevel()).leftBorder,
                )
                BasicTextField(
                    value = titleDraft,
                    onValueChange = {
                        titleDraft = it
                        pushUpdate()
                    },
                    textStyle = typography.title1.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (titleDraft.isEmpty()) {
                            Text(text = "할 일 제목", color = colors.inkSoft, style = typography.title1)
                        }
                        inner()
                    },
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // §4-C ②: inline 메모 field, always visible (the old [메모] chip is removed).
            UntangleTextField(
                value = memoDraft,
                onValueChange = {
                    memoDraft = it
                    pushUpdate()
                },
                placeholder = "메모",
                shape = UntangleTheme.shapes.lg,
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(dimens.space3))

            // §4-C ②: chip row [⚑ 우선순위][⏰ 걸리는 시간] → shared [사진4] dropdown, immediate apply.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                verticalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                ImportancePickerChip(
                    importance = importanceDraft,
                    reflectValue = false,
                    onSelect = {
                        importanceDraft = it
                        pushUpdate()
                    },
                )
                EstimatePickerChip(
                    minutes = minutesDraft,
                    reflectValue = false,
                    onSelect = {
                        minutesDraft = it
                        pushUpdate()
                    },
                )
            }
            Spacer(Modifier.height(dimens.space4))

            // [할 일 쪼개기] — full-width lavender (Solid/Secondary), AI path not built yet:
            // tapping closes the sheet and surfaces the "준비 중" notice on the app snackbar
            // host (the open sheet window would otherwise cover it — issue #71 hoisting).
            UntangleButton(
                text = "할 일 쪼개기",
                onClick = { onIntent(TodoContract.Intent.SplitTodo) },
                role = UntangleButtonRole.Secondary,
                leadingIcon = Icons.Filled.AutoAwesome,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(dimens.space5))

            // 하위 작업 — same row component as the card's inline expand (§4-B ②/③ 공유).
            Text(
                text = "하위 작업",
                style = typography.subtitle1,
                color = colors.ink,
            )
            if (target.subtasks.isNotEmpty()) {
                Spacer(Modifier.height(dimens.space2))
                Column(verticalArrangement = Arrangement.spacedBy(dimens.space1)) {
                    target.subtasks.forEach { subtask ->
                        SubtaskRow(
                            subtask = subtask,
                            onToggle = { onIntent(TodoContract.Intent.ToggleSubtask(subtask)) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(dimens.space3))
            AddSubtaskField(onSubmit = { title -> onIntent(TodoContract.Intent.AddSubtask(title)) })
        }
    }
}

/**
 * The [+ 하위 작업 추가] input (§4-B ③ — mockup's bordered rounded field, no send button):
 * a leading + glyph and a plain field; IME Done inserts immediately with `parentId` and clears.
 * Screen-private on purpose — the 1-consumer shape (bordered, sendless) is this sheet's own.
 */
@Composable
private fun AddSubtaskField(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    var draft by rememberSaveable { mutableStateOf("") }
    val submit: () -> Unit = {
        val trimmed = draft.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed)
            draft = ""
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        modifier = modifier
            .fillMaxWidth()
            .clip(UntangleTheme.shapes.pill)
            .border(UntangleTheme.dimens.hairline, colors.borderStrong, UntangleTheme.shapes.pill)
            .padding(horizontal = UntangleTheme.dimens.space4, vertical = UntangleTheme.dimens.space3),
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = colors.inkSoft,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = typography.body3.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text(text = "하위 작업 추가", color = colors.inkSoft, style = typography.body3)
                }
                inner()
            },
        )
    }
}

/** One row in the options sheet: hairline top divider + icon + label, press-shrink. */
@Composable
private fun SheetOption(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    textColor: Color,
    onClick: () -> Unit,
) {
    HorizontalDivider(
        thickness = UntangleTheme.dimens.hairline,
        color = UntangleTheme.colors.border,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space3),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = UntangleTheme.typography.subtitle1,
            color = textColor,
        )
    }
}

/** Empty state (spec §1 edge): neutral copy + a gentle "쏟아내기" nudge, no negative framing. */
@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    val colors = UntangleTheme.colors
    Column(
        modifier = modifier.padding(horizontal = UntangleTheme.dimens.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        UntangleIconCircle(
            backgroundColor = colors.primaryTint,
            contentColor = colors.lavender,
            size = 72.dp,
        ) {
            Icon(imageVector = Icons.Filled.WavingHand, contentDescription = null)
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space5))
        Text(
            text = "아직 할 일이 없어요",
            style = UntangleTheme.typography.title2,
            color = colors.ink,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space2))
        Text(
            text = "머릿속에 떠오르는 걸 편하게 쏟아내 보세요",
            style = UntangleTheme.typography.body3,
            color = colors.inkSoft,
        )
    }
}

/**
 * Domain [Importance] → designsystem [PriorityLevel] bridge. Explicit `when` (not an ordinal
 * index) so adding/reordering either enum is a compile error here rather than a silent colour
 * mis-map — the check-circle tint (§4-C ①) and both picker dropdowns route through this.
 */
private fun Importance.toPriorityLevel(): PriorityLevel = when (this) {
    Importance.HIGH -> PriorityLevel.High
    Importance.MEDIUM -> PriorityLevel.Medium
    Importance.LOW -> PriorityLevel.Low
}

/** 걸리는 시간 preset minutes (§4-C ②③ dropdown) — labels derived via [estimateLabel] (single source). */
private val ESTIMATE_PRESETS: List<Int> = listOf(5, 15, 30, 60)
