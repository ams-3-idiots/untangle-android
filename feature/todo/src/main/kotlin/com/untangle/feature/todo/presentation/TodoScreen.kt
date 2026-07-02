package com.untangle.feature.todo.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.component.CheckCircle
import com.untangle.core.designsystem.component.PriorityBadge
import com.untangle.core.designsystem.component.UntangleBottomSheet
import com.untangle.core.designsystem.component.UntangleCard
import com.untangle.core.designsystem.component.UntangleFab
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.feature.todo.domain.model.Priority
import com.untangle.feature.todo.domain.model.Todo
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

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
 * Stateless Today (오늘) screen. Renders purely from [state] and hoists every user input
 * through [onIntent]. Warm-paper background, a header (title + today's date), the P1->P4
 * priority sections of [TodoRow]s, the sage AI FAB, and — when a row is long-pressed —
 * the options bottom sheet. Stays `internal` (vertical slice).
 */
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors

    // Jank instrumentation [TEA-251]: attribute frames produced while the Today list is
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
            TodayHeader()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(TODAY_LIST_TEST_TAG),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 14.dp,
                    bottom = 90.dp, // room for the FAB
                ),
            ) {
                Priority.entries.forEach { priority ->
                    val todos = state.groups[priority].orEmpty()
                    if (todos.isNotEmpty()) {
                        item(key = "badge-$priority") {
                            PriorityBadge(
                                priority = PriorityLevel.entries[priority.ordinal],
                                modifier = Modifier.padding(bottom = 9.dp),
                            )
                        }
                        items(items = todos, key = { it.id }) { todo ->
                            TodoRow(
                                todo = todo,
                                onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                                onLongPress = { onIntent(TodoContract.Intent.LongPress(todo)) },
                                modifier = Modifier
                                    .padding(bottom = 9.dp)
                                    .testTag(TODO_ITEM_TEST_TAG),
                            )
                        }
                        item(key = "gap-$priority") { Spacer(Modifier.height(11.dp)) }
                    }
                }
            }
        }

        UntangleFab(
            onClick = { onIntent(TodoContract.Intent.OpenChatFab) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 28.dp)
                .testTag(CHAT_FAB_TEST_TAG),
        )
    }

    state.sheetTarget?.let { target ->
        TodoOptionsSheet(target = target, onIntent = onIntent)
    }
}

/** Header: "오늘" (25sp w800) on the left, today's date ("6월 19일 · 금") on the right. */
@Composable
private fun TodayHeader() {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography
    val dateLabel = remember { todayLabel(LocalDate.now()) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "오늘",
            style = typography.headlineLarge.copy(fontSize = 25.sp),
            color = colors.ink,
        )
        Text(
            text = dateLabel,
            style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.inkSoft,
        )
    }
}

/**
 * Feature-local Today row: a white card with the priority left-accent stripe, a toggle
 * check circle, and the title (line-through + muted when done). Long-press opens the
 * options sheet.
 */
@Composable
private fun TodoRow(
    todo: Todo,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val level = PriorityLevel.entries[todo.priority.ordinal]

    UntangleCard(
        modifier = modifier.fillMaxWidth(),
        onLongClick = onLongPress,
        leftAccentColor = colors.priority(level).leftBorder,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            CheckCircle(checked = todo.done, onToggle = onToggle)
            Text(
                text = todo.title,
                style = UntangleTheme.typography.titleSmall,
                color = if (todo.done) colors.doneText else colors.ink,
                textDecoration = if (todo.done) TextDecoration.LineThrough else null,
            )
        }
    }
}

/**
 * Long-press options sheet (DESIGN-SPEC §2): title = the todo, subtitle, then the three
 * actions (쪼개기 / 수정 / 삭제), each with a hairline top divider.
 *
 * [UntangleBottomSheet] exposes an experimental material3 `SheetState` default param, so
 * the call site opts in (the atom itself handles the M3 sheet internals).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodoOptionsSheet(
    target: Todo,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    val colors = UntangleTheme.colors
    val typography = UntangleTheme.typography

    UntangleBottomSheet(onDismissRequest = { onIntent(TodoContract.Intent.CloseSheet) }) {
        Text(
            text = target.title,
            style = typography.titleLarge,
            color = colors.ink,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "이 할 일로 무엇을 할까요?",
            style = typography.bodySmall,
            color = colors.inkSoft,
        )
        Spacer(Modifier.height(10.dp))

        SheetOption(
            icon = Icons.Filled.ContentCut,
            label = "할 일 쪼개기",
            iconTint = colors.lavender,
            textColor = colors.lavenderInk,
            onClick = { onIntent(TodoContract.Intent.SheetSplit) },
        )
        SheetOption(
            icon = Icons.Filled.Edit,
            label = "할 일 수정",
            iconTint = colors.ink,
            textColor = colors.ink,
            onClick = { onIntent(TodoContract.Intent.SheetEdit) },
        )
        SheetOption(
            icon = Icons.Outlined.DeleteOutline,
            label = "할 일 삭제",
            iconTint = colors.danger,
            textColor = colors.danger,
            onClick = { onIntent(TodoContract.Intent.SheetDelete) },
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
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = UntangleTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
        )
    }
}

/** Formats today's date as "M월 d일 · E" with Korean short day-of-week (e.g. "6월 19일 · 금"). */
private fun todayLabel(date: LocalDate): String {
    val dayOfWeek = date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.KOREAN)
    return "${date.monthValue}월 ${date.dayOfMonth}일 · $dayOfWeek"
}
