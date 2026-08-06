package com.untangle.feature.todo.presentation

import androidx.compose.animation.Crossfade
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
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackScrollJank
import com.untangle.core.ui.component.UntangleEmptyState
import com.untangle.core.ui.component.UntangleLoadingState
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.component.AddTodoSheet
import com.untangle.feature.todo.presentation.component.EditTodoSheet
import com.untangle.feature.todo.presentation.component.HomeHeader
import com.untangle.feature.todo.presentation.component.homeItems

/**
 * UiAutomator tags for the Baseline Profile / Macrobenchmark journey (found via single-arg
 * `By.res(tag)` — the app root sets `testTagsAsResourceId`, so the raw tag string *is* the
 * resource name). :baselineprofile is a com.android.test module that cannot depend on any
 * project module, so `BaselineProfileGenerator.kt` keeps hardcoded copies of these strings —
 * keep them in sync when renaming.
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"
internal const val CHAT_FAB_TEST_TAG = "chat_fab"

/**
 * Stateless 홈 화면 — [state]만으로 렌더하고 입력은 전부 [onIntent]로 hoist. 본문은 로딩/빈/flat
 * 리스트 3분기, 추가·편집 시트는 on-demand. 화면 전용 컴포저블은 `presentation/component/` 소재.
 */
@Composable
internal fun TodoScreen(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val dimens = UntangleTheme.dimens

    // 홈 리스트 스크롤 프레임을 "todo:list" 상태로 귀속(집계 리포터의 스크롤 세그먼트 flush 트리거).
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

            Crossfade(
                targetState = state.body,
                animationSpec = UntangleTheme.motion.spec(),
                label = "todo_body",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { body ->
                when (body) {
                    TodoBody.Loading -> TodoLoadingBody(modifier = Modifier.fillMaxSize())
                    TodoBody.Empty -> TodoEmptyBody(modifier = Modifier.fillMaxSize())
                    TodoBody.Items -> TodoListBody(
                        state = state,
                        onIntent = onIntent,
                        listState = listState,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        // `semantics { }`는 비-Composable 람다라 라벨을 밖에서 읽어 넘긴다.
        val fabContentDescription = stringResource(R.string.todo_fab_cd_open_chat)

        // AI FAB — [TangleFace]는 정사각을 자체 그라디언트로 채우므로 배경 없이 원형 클립 + 호출부
        // 글로우(섀도는 호출부 소관이 마스코트 계약).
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
                .semantics { contentDescription = fabContentDescription }
                .testTag(CHAT_FAB_TEST_TAG),
        ) {
            TangleFace(eyesUp = true, size = dimens.fabSize)
        }
    }

    if (state.isAddSheetOpen) {
        AddTodoSheet(
            onSubmit = { title, minutes, memo ->
                onIntent(TodoContract.Intent.SubmitNewTodo(title, minutes, memo))
            },
            onDismiss = { onIntent(TodoContract.Intent.CloseAddSheet) },
        )
    }

    state.editTarget?.let { target ->
        EditTodoSheet(target = target, onIntent = onIntent, completingIds = state.completingIds)
    }
}

/**
 * 본문 3분기 = 크로스페이드의 전환 축. [TodoContract.State] 전체를 targetState로 두면 할 일 하나가
 * 바뀔 때마다 본문이 통째로 교차 페이드되므로, 축은 이 값 하나뿐이다.
 */
private enum class TodoBody { Loading, Empty, Items }

private val TodoContract.State.body: TodoBody
    get() = when {
        isLoading -> TodoBody.Loading
        isEmpty -> TodoBody.Empty
        else -> TodoBody.Items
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
        homeItems(state = state, onIntent = onIntent)
    }
}
