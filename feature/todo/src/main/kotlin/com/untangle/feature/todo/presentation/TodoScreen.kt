package com.untangle.feature.todo.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.presentation.component.AddTodoSheet
import com.untangle.feature.todo.presentation.component.EditTodoSheet
import com.untangle.feature.todo.presentation.component.HomeHeader
import com.untangle.feature.todo.presentation.component.TodoOptionsSheet
import com.untangle.feature.todo.presentation.component.homeSections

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
 * Stateless "할 일"(홈) screen (TEA-295, home IA overhaul #99). Renders purely from [state] and
 * hoists every user input through [onIntent]. Paper background, a header (dynamic title1 copy + the
 * [+]/[≡] action buttons), a body that is one of loading / empty / the importance-bucketed section
 * list (지금/이어서/나중에 할 일 + 완료), the primary AI FAB, and — on demand — the manual-add sheet,
 * the options sheet and the edit sheet. Todo is offline-only (Room = SSOT), so there is no
 * sync-error body. Stays `internal` (vertical slice); the body branches and every screen-only
 * composable live in the sibling `presentation/component/` package (`internal`).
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
            .background(colors.background.gray),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            HomeHeader(
                isEmpty = state.isEmpty,
                isMenuOpen = state.isMenuOpen,
                onIntent = onIntent,
            )

            // Body: initial load → spinner; genuinely empty → the shared empty state; otherwise
            // the three-section list. Offline-only (Room = SSOT), so there is no sync-error branch.
            val bodyModifier = Modifier
                .fillMaxWidth()
                .weight(1f)
            when {
                state.isLoading -> TodoLoadingBody(modifier = bodyModifier)
                state.isEmpty -> TodoEmptyBody(modifier = bodyModifier)
                else -> TodoListBody(
                    state = state,
                    onIntent = onIntent,
                    listState = listState,
                    modifier = bodyModifier,
                )
            }
        }

        // Primary AI FAB (#99): the 탱글 마스코트 [TangleFace] in a circular 64dp surface. The
        // mascot draws its own periwinkle gradient fill, so no background is needed — clip it to a
        // circle and keep the call-site periwinkle glow (the shadow is a call-site concern — TEA-293)
        // plus the press-shrink feedback used elsewhere. eyesUp = the friendly resting look.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = dimens.gutter, bottom = dimens.space7)
                .shadow(
                    elevation = dimens.fabElevation,
                    shape = CircleShape,
                    spotColor = colors.primary.normal,
                    ambientColor = colors.primary.normal,
                )
                .clip(CircleShape)
                .size(dimens.fabSize)
                .pressScaleClickable(onClick = { onIntent(TodoContract.Intent.OpenChatFab) })
                .semantics { contentDescription = "AI 코플래너 열기" }
                .testTag(CHAT_FAB_TEST_TAG),
        ) {
            TangleFace(eyesUp = true, size = dimens.fabSize)
        }
    }

    if (state.isAddSheetOpen) {
        AddTodoSheet(
            onSubmit = { title, importance, minutes, memo ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, importance, minutes, memo))
            },
            onAddThenEdit = { title, importance, minutes, memo ->
                onIntent(TodoContract.Intent.AddThenEdit(title, importance, minutes, memo))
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

/** Initial-load body: the shared centered spinner (until the first Room emission arrives). */
@Composable
private fun TodoLoadingBody(modifier: Modifier = Modifier) {
    UntangleLoadingState(modifier = modifier)
}

/** Empty-state body: shown when there is nothing at all in any section. */
@Composable
private fun TodoEmptyBody(modifier: Modifier = Modifier) {
    UntangleEmptyState(
        // useMascot defaults true, so the 탱글 마스코트 renders and [icon] is only the fallback;
        // UntangleIcons.Checkboard keeps the fallback on-brand and drops the Material import (#99).
        icon = UntangleIcons.Checkboard,
        title = "아직 할 일이 없어요",
        description = "머릿속에 떠오르는 할 일들을 탱글이에게 편하게 쏟아내보세요",
        modifier = modifier,
    )
}

/**
 * The home list (#99): the active tasks bucketed by importance into 지금 / 이어서 / 나중에 할 일,
 * then the collapsed 완료 section. Carries the [TODAY_LIST_TEST_TAG].
 */
@Composable
private fun TodoListBody(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    LazyColumn(
        state = listState,
        modifier = modifier.testTag(TODAY_LIST_TEST_TAG),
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
