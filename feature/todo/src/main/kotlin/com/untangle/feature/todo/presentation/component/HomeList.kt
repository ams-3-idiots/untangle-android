package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.presentation.TODO_ITEM_TEST_TAG
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState

/**
 * 완료 자리로의 하단 이동은 지연 커밋의 결실이라 명시 스프링 `placementSpec`으로 애니메이트한다 —
 * `animateItem` 기본 tween은 눈에 잘 안 띈다.
 *
 * [doneHidden]이면 완료한 할 일을 그리지 않는다. 체크 지연 중인 행은 아직 active라, 지연이 끝나 done으로
 * 옮겨 가는 순간 사라진다.
 */
internal fun LazyListScope.homeItems(
    home: TodoHomeUiState.Success,
    swipeOpenId: String?,
    doneHidden: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    items(items = if (doneHidden) home.active else home.items, key = { it.id }) { todo ->
        val active = todo.status == TaskStatus.ACTIVE
        val isSwipeOpen = swipeOpenId == todo.id
        val moveDateAction = CustomAccessibilityAction(stringResource(R.string.todo_card_action_move_date)) {
            onIntent(TodoContract.Intent.OpenDateSheet(todo.id))
            true
        }
        val deleteAction = CustomAccessibilityAction(stringResource(R.string.todo_delete)) {
            onIntent(TodoContract.Intent.SwipeDelete(todo.id))
            true
        }
        TodoSwipeBox(
            open = isSwipeOpen,
            onOpen = { onIntent(TodoContract.Intent.OpenSwipe(todo.id)) },
            onClose = { onIntent(TodoContract.Intent.CloseSwipe) },
            onMoveDate = { onIntent(TodoContract.Intent.OpenDateSheet(todo.id)) },
            onDelete = { onIntent(TodoContract.Intent.SwipeDelete(todo.id)) },
            modifier = Modifier
                .animateItem(
                    placementSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = IntOffset.VisibilityThreshold,
                    ),
                )
                .padding(bottom = UntangleTheme.dimens.space3)
                .testTag(TODO_ITEM_TEST_TAG),
        ) {
            TodoCard(
                todo = todo,
                onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
                completingIds = home.completingIds,
                // 완료한 카드도 연다 — 완료가 편집을 막을 이유가 없고, 시트가 제목·집중 시간·하위 작업을
                // 보여 주는 유일한 자리다.
                onCardClick = {
                    onIntent(
                        if (isSwipeOpen) TodoContract.Intent.CloseSwipe else TodoContract.Intent.EditTodo(todo.id),
                    )
                },
                expanded = todo.id !in home.collapsedIds,
                onToggleExpand = if (active) {
                    { onIntent(TodoContract.Intent.ToggleExpand(todo.id)) }
                } else {
                    null
                },
                onToggleSubtask = if (active) {
                    { subtask -> onIntent(TodoContract.Intent.ToggleSubtask(subtask)) }
                } else {
                    null
                },
                // 카드의 클릭 노드와 같은 노드여야 TalkBack이 동작을 읽는다.
                modifier = Modifier.semantics { customActions = listOf(moveDateAction, deleteAction) },
            )
        }
    }
}
