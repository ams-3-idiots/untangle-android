package com.untangle.feature.todo.presentation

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleBadge
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleCheckbox
import com.untangle.core.designsystem.component.UntangleChip
import com.untangle.core.designsystem.component.UntangleChipStyle
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.component.UntangleIconCircle
import com.untangle.core.designsystem.component.UntangleProgressBar
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.defaultBadgeLabel
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleInputBar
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
            onSubmit = { title, minutes -> onIntent(TodoContract.Intent.SubmitNewTodo(title, minutes)) },
            onDismiss = { onIntent(TodoContract.Intent.CloseAddSheet) },
        )
    }

    state.optionsTarget?.let { target ->
        TodoOptionsSheet(target = target, onIntent = onIntent)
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
                modifier = Modifier
                    .padding(bottom = UntangleTheme.dimens.space3)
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
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space3),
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
                    modifier = Modifier.padding(bottom = UntangleTheme.dimens.space3),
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
 * A single home card (spec §3). Layout adapts to [Todo.status]:
 *  - ACTIVE  — icon circle + title + check(unchecked); meta row (importance badge + 예상 시간);
 *    progress bar + "n/m" + "↳ 다음:" when the parent has subtasks. Long-press opens the options
 *    sheet; the card body itself is not tappable yet (detail screen is a follow-up).
 *  - DONE    — icon circle + muted/strikethrough title + check(checked); unchecking restores it.
 *  - ARCHIVED — icon circle + muted title + restore hint; tapping the card restores it.
 *
 * No overdue/late/warning affordances anywhere (REQ-TD-7).
 */
@Composable
private fun TodoCard(
    todo: Todo,
    modifier: Modifier = Modifier,
    onToggle: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onCardClick: (() -> Unit)? = null,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    val typography = UntangleTheme.typography
    val done = todo.status == TaskStatus.DONE
    val archived = todo.status == TaskStatus.ARCHIVED
    val (circleBackground, circleForeground) = iconTintFor(todo.id)

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onCardClick,
        onLongClick = onLongPress,
        contentPadding = PaddingValues(dimens.space5),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimens.space3),
        ) {
            UntangleIconCircle(
                backgroundColor = circleBackground,
                contentColor = circleForeground,
            ) {
                Icon(imageVector = iconFor(todo.id), contentDescription = null)
            }
            Text(
                text = todo.title,
                style = typography.title2,
                color = if (done || archived) colors.doneText else colors.ink,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                modifier = Modifier.weight(1f),
            )
            when {
                archived -> Icon(
                    imageVector = Icons.Filled.Unarchive,
                    contentDescription = "복원",
                    tint = colors.inkSoft,
                    modifier = Modifier.size(dimens.checkCircle),
                )

                onToggle != null -> UntangleCheckbox(checked = done, onToggle = onToggle)
            }
        }

        // ACTIVE-only meta + progress (완료/보관함 stay minimal).
        if (!done && !archived) {
            val level = PriorityLevel.entries[todo.importance.ordinal]
            Spacer(Modifier.height(dimens.space3))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            ) {
                ImportanceBadge(level)
                todo.estimatedMinutes?.let { minutes ->
                    Text(
                        text = "${minutes}분",
                        style = typography.caption1,
                        color = colors.inkSoft,
                    )
                }
            }

            todo.subtaskProgress?.let { progress ->
                Spacer(Modifier.height(dimens.space3))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dimens.space2),
                ) {
                    UntangleProgressBar(
                        progress = progress.fraction,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${progress.done}/${progress.total}",
                        style = typography.caption1,
                        color = colors.inkSoft,
                    )
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = colors.inkSoft,
                        modifier = Modifier.size(16.dp),
                    )
                }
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
    }
}

/**
 * Screen-local importance badge (compose-component §2 — the importance-tinted [UntangleBadge]
 * wrapper): 높음/중간/낮음 with the level's badge colours.
 */
@Composable
private fun ImportanceBadge(level: PriorityLevel) {
    val palette = UntangleTheme.colors.priority(level)
    UntangleBadge(
        text = level.defaultBadgeLabel(),
        backgroundColor = palette.badgeBackground,
        contentColor = palette.badgeForeground,
    )
}

/**
 * Manual-add sheet (spec §4): title + the shared [UntangleInputBar] (core:ui) + a row of
 * 예상 시간 preset chips. Submitting inserts immediately (§2, zero latency) and closes the sheet;
 * the selected estimate is sheet-local state that resets each time the sheet reopens.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddTodoSheet(
    onSubmit: (String, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens
    var selectedMinutes by rememberSaveable { mutableStateOf<Int?>(null) }

    UntangleBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = "다음은 뭘 해야 할까요?",
            style = UntangleTheme.typography.title2,
            color = colors.ink,
        )
        Spacer(Modifier.height(dimens.space4))

        UntangleInputBar(
            onSend = { title -> onSubmit(title, selectedMinutes) },
            placeholder = "할 일을 빠르게 적어보세요",
        )
        Spacer(Modifier.height(dimens.space3))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dimens.space2),
            verticalArrangement = Arrangement.spacedBy(dimens.space2),
        ) {
            // Static "할 일" label (§4 — 정적 라벨 수준, not a filter).
            UntangleBadge(
                text = "할 일",
                backgroundColor = colors.paperSunk,
                contentColor = colors.inkSoft,
                textStyle = UntangleTheme.typography.subtitle2,
            )
            ESTIMATE_PRESETS.forEach { (label, minutes) ->
                val selected = selectedMinutes == minutes
                UntangleChip(
                    text = label,
                    onClick = { selectedMinutes = if (selected) null else minutes },
                    style = if (selected) UntangleChipStyle.Primary else UntangleChipStyle.Neutral,
                )
            }
            // [더보기] is intentionally unwired (§4).
            UntangleChip(
                text = "더보기",
                onClick = { /* unwired per spec §4 */ },
                style = UntangleChipStyle.Neutral,
            )
        }
    }
}

/**
 * Long-press options sheet (spec §3): the todo title, then the two actions — 보관 / 삭제.
 * (The old 쪼개기/수정 items are removed for TEA-295.)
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

/** 예상 시간 preset chips (§4) — label + estimatedMinutes. */
private val ESTIMATE_PRESETS: List<Pair<String, Int>> = listOf(
    "15분" to 15,
    "30분" to 30,
    "1시간" to 60,
)

/**
 * Demo card decoration (spec §3 — icon/tint are NOT persisted; presentation derives them from
 * [Todo.id]). The glyph cycles through a small neutral set and the tint through the three soft
 * category circles (primary / peach / mint). Purely cosmetic.
 */
private val DEMO_ICONS: List<ImageVector> = listOf(
    Icons.Filled.WavingHand,
    Icons.Filled.Bolt,
    Icons.Filled.Psychology,
    Icons.Filled.Spa,
    Icons.AutoMirrored.Filled.MenuBook,
    Icons.Filled.LocalCafe,
)

private fun iconFor(id: Long): ImageVector =
    DEMO_ICONS[((id % DEMO_ICONS.size).toInt() + DEMO_ICONS.size) % DEMO_ICONS.size]

@Composable
private fun iconTintFor(id: Long): Pair<Color, Color> {
    val colors = UntangleTheme.colors
    return when (((id % 3).toInt() + 3) % 3) {
        0 -> colors.primaryTint to colors.lavender
        1 -> colors.peachTint to colors.peach
        else -> colors.mintSurface to colors.mint
    }
}
