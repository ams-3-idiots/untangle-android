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
import com.untangle.feature.todo.presentation.component.homeItems

/**
 * `:baselineprofile`은 `com.android.test` 모듈이라 프로젝트 모듈에 의존할 수 없어
 * `BaselineProfileGenerator.kt`가 이 문자열들을 하드코딩 복제한다 — 리네임 시 동반 수정.
 */
internal const val TODAY_LIST_TEST_TAG = "today_list"
internal const val TODO_ITEM_TEST_TAG = "todo_item"
internal const val CHAT_FAB_TEST_TAG = "chat_fab"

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

        // [TangleFace]는 정사각을 자체 그라디언트로 채운다 — 원형 클립과 글로우는 호출부 책임이다.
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
        title = "아직 할 일이 없어요",
        description = "머릿속에 떠오르는 할 일들을 탱글이에게 편하게 쏟아내보세요",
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
            bottom = 96.dp, // FAB에 가리지 않을 여백
        ),
    ) {
        homeItems(state = state, onIntent = onIntent)
    }
}
