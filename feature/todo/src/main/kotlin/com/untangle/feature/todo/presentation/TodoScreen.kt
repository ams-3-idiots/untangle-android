package com.untangle.feature.todo.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WavingHand
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleIconButton
import com.untangle.core.designsystem.component.UntangleIconButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleErrorState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.domain.model.SyncError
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
 * Stateless "할 일"(홈) screen (TEA-295). Renders purely from [state] and hoists every user input
 * through [onIntent]. Paper background, a header (display1 title + action pill), three sections
 * (활성 "할 일" / collapsed "완료" / collapsed "보관함") of [com.untangle.feature.todo.presentation.component.TodoCard]s,
 * the primary AI FAB, and — on demand — the manual-add sheet and the long-press options sheet.
 * Stays `internal` (vertical slice). Screen-only composables live in the sibling
 * `presentation/component/` package (`internal`).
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

            // Body [#77, #83]: initial load → spinner; cold sync failure (empty + a *cold-worthy*
            // error) → full-screen error view with a working retry; genuinely empty → the shared
            // empty state; otherwise the three-section list. The warm case (cached data + a failed
            // sync) falls through to the list here — the error is a transient snackbar, never a
            // screen swap (offline-first: data is never replaced by an error view). Offline is not
            // cold-worthy (#83): [SyncError.toColdContent] returns null for it, so an empty + offline
            // sync lands on the empty state, not a full-screen block (the local home works offline).
            val cold = state.syncError?.toColdContent()
            when {
                state.isLoading -> UntangleLoadingState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )

                state.isEmpty && cold != null -> UntangleErrorState(
                    icon = cold.icon,
                    title = cold.title,
                    description = cold.description,
                    onRetry = { onIntent(TodoContract.Intent.RetrySync) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )

                state.isEmpty -> UntangleEmptyState(
                    icon = Icons.Filled.WavingHand,
                    title = "아직 할 일이 없어요",
                    description = "머릿속에 떠오르는 걸 편하게 쏟아내 보세요",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )

                else -> LazyColumn(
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

/** Copy + glyph for the full-screen cold error/offline view [#77]. */
private data class ColdErrorContent(
    val icon: ImageVector,
    val title: String,
    val description: String,
)

/**
 * [SyncError] → cold-state (icon, title, description), or `null` when the error must not take over
 * the screen [#77, #83]. Only reached when there is **no** cached data to show (the warm path keeps
 * the list + a transient snackbar via [SyncError.toUserMessage] instead), so the copy is framed for
 * a standalone screen with a retry.
 *
 * [SyncError.OFFLINE] returns `null` (iOS PR #36 back-feed, #83): the "할 일" home is offline-first
 * (local Room = SSOT), so it stays fully usable with no network — a full-screen offline block would
 * wrongly signal "unusable without a connection". Offline is surfaced only as a warm snackbar
 * (TodoViewModel.runSync); the cold view is reserved for server/auth/unknown, which share the
 * generic error glyph + "다시 시도해 주세요".
 */
private fun SyncError.toColdContent(): ColdErrorContent? = when (this) {
    SyncError.OFFLINE -> null

    SyncError.SERVER -> ColdErrorContent(
        icon = Icons.Filled.ErrorOutline,
        title = "서버가 잠시 불안정해요",
        description = "다시 시도해 주세요",
    )

    SyncError.UNAUTHORIZED -> ColdErrorContent(
        icon = Icons.Filled.ErrorOutline,
        title = "로그인이 필요해요",
        description = "다시 시도해 주세요",
    )

    SyncError.UNKNOWN -> ColdErrorContent(
        icon = Icons.Filled.ErrorOutline,
        title = "할 일을 불러오지 못했어요",
        description = "다시 시도해 주세요",
    )
}
