package com.untangle.feature.todo.presentation

import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.presentation.component.AddTodoSheet
import com.untangle.feature.todo.presentation.component.EditTodoSheet
import com.untangle.feature.todo.presentation.component.FeedbackSheet
import com.untangle.feature.todo.presentation.component.HomeHeader
import com.untangle.feature.todo.presentation.component.NowNextStack
import com.untangle.feature.todo.presentation.component.homeItems
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.HomeCardUiState
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState

/**
 * :baselineprofile은 com.android.test 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`가 이 문자열들을 하드코딩으로 복제한다 — 리네임 시 동반 수정.
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"
internal const val CHAT_FAB_TEST_TAG = "chat_fab"

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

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
                state = state,
                onIntent = onIntent,
            )

            // contentKey = 변형 종류와 뷰 모드의 쌍이다 — 같은 Success 안에서 데이터만 바뀌어도
            // (체크 토글 등) 본문이 통째로 교차 페이드되지 않으면서, 뷰를 바꿀 때는 페이드된다.
            val viewMode = state.cardState.viewMode
            val transition = updateTransition(state.home to viewMode, label = "todo_body")
            transition.Crossfade(
                contentKey = { (home, mode) -> home::class to mode },
                animationSpec = UntangleTheme.motion.spec(),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { (home, mode) ->
                when (home) {
                    is TodoHomeUiState.Loading -> TodoLoadingBody(modifier = Modifier.fillMaxSize())
                    // 로딩과 오늘 0개 빈 상태는 뷰 모드와 무관하게 기존 본문을 그린다.
                    is TodoHomeUiState.Empty -> TodoEmptyBody(modifier = Modifier.fillMaxSize())
                    is TodoHomeUiState.Success -> if (mode == HomeViewMode.LIST) {
                        TodoListBody(
                            home = home,
                            onIntent = onIntent,
                            listState = listState,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        TodoCardBody(
                            card = state.card,
                            onIntent = onIntent,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // 하단 버튼은 본문 밖에 둔다 — 카드 뷰와 목록 뷰가 같은 버튼을 쓴다.
            if (state.home is TodoHomeUiState.Success) {
                BottomAction(
                    isQueueEmpty = state.card?.now == null,
                    onIntent = onIntent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = dimens.gutter, end = dimens.gutter, bottom = dimens.space5),
                )
            }
        }

        val fabContentDescription = stringResource(R.string.todo_fab_cd_open_chat)

        // [TangleFace]는 정사각을 채우므로 원형 클립·글로우는 호출부 소관이 마스코트 계약.
        // 카드 뷰에는 FAB 를 그리지 않는다 — Figma 의 카드 화면에 없다.
        if (state.cardState.viewMode == HomeViewMode.LIST) Box(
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
                .semantics { contentDescription = fabContentDescription }
                .testTag(CHAT_FAB_TEST_TAG),
        ) {
            TangleFace(eyesUp = true, size = dimens.fabSize)
        }
    }

    if (state.isAddSheetVisible) {
        AddTodoSheet(
            onSubmit = { title, minutes, memo, remindAt ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, minutes, memo, remindAt))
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
            onIntent = onIntent,
        )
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

/**
 * 카드 뷰 본문의 세 모양 — 지금 있음 · 다음 없음(스택 안에서 갈린다) · 전부 완료. 완료 버튼은
 * 앞 카드가 있을 때만 있다.
 */
@Composable
private fun TodoCardBody(
    card: HomeCardUiState?,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimens = UntangleTheme.dimens
    if (card?.now == null) {
        AllDoneBody(modifier = modifier)
        return
    }
    Column(
        modifier = modifier.padding(horizontal = dimens.gutter),
    ) {
        NowNextStack(
            card = card,
            onIntent = onIntent,
            modifier = Modifier.padding(top = dimens.space2),
        )
        UntangleButton(
            text = stringResource(R.string.todo_card_complete),
            onClick = { onIntent(TodoContract.Intent.CompleteNow) },
            leadingIcon = UntangleIcons.Check,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = dimens.space5),
        )
    }
}

/**
 * 전부 완료. 기존 [TodoEmptyBody]와 문구가 다르다 — 그쪽은 오늘 배정분이 0개일 때이고 그 조건에
 * 챗 자동 오픈이 걸려 있다. 여기서는 걸지 않는다.
 */
@Composable
private fun AllDoneBody(modifier: Modifier = Modifier) {
    UntangleEmptyState(
        icon = UntangleIcons.Check,
        title = stringResource(R.string.todo_card_all_done_title),
        description = stringResource(R.string.todo_card_all_done_description),
        modifier = modifier,
    )
}

/** 큐가 비지 않았으면 '다음 작업 고르기', 비었으면 '할 일 전체 보기'다. */
@Composable
private fun BottomAction(
    isQueueEmpty: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    UntangleButton(
        text = stringResource(
            if (isQueueEmpty) R.string.todo_card_view_all else R.string.todo_card_pick_next,
        ),
        onClick = {
            onIntent(
                if (isQueueEmpty) {
                    TodoContract.Intent.SetViewMode(HomeViewMode.LIST)
                } else {
                    TodoContract.Intent.OpenPickSheet
                },
            )
        },
        // Outlined 전열은 디자이너 컴포넌트 시트가 확정되기 전까지 Solid 폴백이라, Figma 의 흰 pill
        // 대신 이미 정의된 Assistive(Gray100 + 보더)를 쓴다. 시트가 확정되면 그때 맞춘다.
        style = UntangleButtonStyle.Solid,
        role = UntangleButtonRole.Assistive,
        leadingIcon = UntangleIcons.Align,
        modifier = modifier,
    )
}

@Composable
private fun TodoListBody(
    home: TodoHomeUiState.Success,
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
            bottom = 96.dp,
        ),
    ) {
        homeItems(home = home, onIntent = onIntent)
    }
}
