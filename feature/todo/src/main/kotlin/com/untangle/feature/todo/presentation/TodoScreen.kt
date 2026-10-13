package com.untangle.feature.todo.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.time.logicalToday
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.DateSheet
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.component.AddTodoSheet
import com.untangle.feature.todo.presentation.component.EditTodoSheet
import com.untangle.feature.todo.presentation.component.FeedbackSheet
import com.untangle.feature.todo.presentation.component.HomeHeader
import com.untangle.feature.todo.presentation.component.SelectionActionBar
import com.untangle.feature.todo.presentation.component.SelectionHeader
import com.untangle.feature.todo.presentation.component.homeItems
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import kotlinx.coroutines.flow.first

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`가 이 문자열들을 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors

    val listState = rememberLazyListState()
    TrackScrollJank(scrollableState = listState, stateName = "todo:list")
    val selectedIds = state.selectedIds

    BackHandler(enabled = selectedIds != null) { onIntent(TodoContract.Intent.EndSelection) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background.gray)
            .statusBarsPadding(),
    ) {
        if (selectedIds != null) {
            SelectionHeader(count = selectedIds.size, onIntent = onIntent)
        } else {
            HomeHeader(
                state = state,
                onIntent = onIntent,
            )
        }

        // contentKey = 변형 종류다 — 같은 Success 안에서 데이터만 바뀌어도(체크 토글 등)
        // 본문이 통째로 교차 페이드되지 않는다.
        val transition = updateTransition(state.home, label = "todo_body")
        transition.Crossfade(
            contentKey = { it::class },
            animationSpec = tween(durationMillis = 250),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { home ->
            when (home) {
                is TodoHomeUiState.Loading -> TodoLoadingBody(modifier = Modifier.fillMaxSize())
                is TodoHomeUiState.Empty -> TodoEmptyBody(modifier = Modifier.fillMaxSize())
                is TodoHomeUiState.Success -> TodoListBody(
                    home = home,
                    swipeOpenId = state.swipeOpenId,
                    selectedIds = selectedIds,
                    doneHidden = state.isDoneHidden,
                    onIntent = onIntent,
                    listState = listState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (selectedIds != null) {
            SelectionActionBar(enabled = selectedIds.isNotEmpty(), onIntent = onIntent)
        }
    }

    if (state.isAddSheetVisible) {
        AddTodoSheet(
            onSubmit = { title, minutes, memo ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, minutes, memo))
            },
            onDismiss = { onIntent(TodoContract.Intent.CloseAddSheet) },
        )
    }

    state.feedbackStage?.let { stage ->
        FeedbackSheet(
            stage = stage,
            onSend = { onIntent(TodoContract.Intent.SendFeedback(it)) },
            onDismiss = { onIntent(TodoContract.Intent.CloseFeedbackSheet) },
        )
    }

    state.edit?.let { edit ->
        EditTodoSheet(
            draft = edit.draft,
            isDiscardDialogVisible = edit.isDiscardDialogVisible,
            isDirty = edit.isDirty,
            hasSavedReminder = edit.hasSavedReminder,
            onIntent = onIntent,
        )
    }

    if (state.dateSheetTodoId != null || state.isSelectionDateSheetVisible) {
        key(state.dateSheetKey) {
            DateSheet(
                day = null,
                startTime = null,
                remindBeforeMinutes = null,
                today = remember { logicalToday() },
                onConfirm = { day, startTime, remindBeforeMinutes ->
                    onIntent(TodoContract.Intent.ConfirmDateSheet(day, startTime, remindBeforeMinutes))
                },
                onDismiss = { onIntent(TodoContract.Intent.CloseDateSheet) },
            )
        }
    }
}

@Composable
private fun TodoLoadingBody(modifier: Modifier = Modifier) {
    UntangleLoadingState(modifier = modifier)
}

@Composable
private fun TodoEmptyBody(modifier: Modifier = Modifier) {
    UntangleEmptyState(
        // useMascot 기본 true — icon은 마스코트 미사용 시의 폴백일 뿐이다.
        icon = UntangleIcons.Checkboard,
        title = stringResource(R.string.todo_empty_title),
        description = stringResource(R.string.todo_empty_description),
        modifier = modifier,
    )
}

@Composable
private fun TodoListBody(
    home: TodoHomeUiState.Success,
    swipeOpenId: String?,
    selectedIds: Set<String>?,
    doneHidden: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    val swipeOpen = swipeOpenId != null
    LaunchedEffect(listState, swipeOpen) {
        if (!swipeOpen) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.first { it }
        onIntent(TodoContract.Intent.CloseSwipe)
    }
    // LazyColumn은 보이던 첫 카드를 붙잡아 그 위에 들어온 카드를 화면 밖에 둔다 — 맨 위를 보던 중
    // 되돌린 할 일이 맨 위로 돌아오면 보이게 한다. 효과로 미루면 이미 측정이 끝나 늦으므로 컴포지션에서 요청한다.
    val firstId = home.items.firstOrNull()?.id
    val shownFirst = remember { arrayOf(firstId) }
    if (shownFirst[0] != firstId) {
        shownFirst[0] = firstId
        Snapshot.withoutReadObservation {
            if (!listState.canScrollBackward) listState.requestScrollToItem(0)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier
            .testTag(TODAY_LIST_TEST_TAG)
            // 카드·버튼의 누르기는 자기가 소비하므로 여기 닿는 누르기는 목록의 빈 곳이다.
            .pointerInput(swipeOpen) {
                if (swipeOpen) detectTapGestures { onIntent(TodoContract.Intent.CloseSwipe) }
            },
        contentPadding = PaddingValues(
            start = dimens.gutter,
            end = dimens.gutter,
            top = dimens.space1,
            bottom = dimens.space5,
        ),
    ) {
        homeItems(
            home = home,
            swipeOpenId = swipeOpenId,
            selectedIds = selectedIds,
            doneHidden = doneHidden,
            onIntent = onIntent,
        )
    }
}
