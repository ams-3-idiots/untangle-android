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
import androidx.compose.ui.semantics.stateDescription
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
 */
internal fun LazyListScope.homeItems(
    home: TodoHomeUiState.Success,
    swipeOpenId: String?,
    selectedIds: Set<String>?,
    doneHidden: Boolean,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    // 체크 지연 중인 행은 아직 active라 숨김 중에도 보인다 — 커밋 재방출로 done이 되면 사라진다.
    items(items = home.visibleItems(doneHidden), key = { it.id }) { todo ->
        val active = todo.status == TaskStatus.ACTIVE
        val selected = selectedIds?.let { todo.id in it }
        val selectedCd = stringResource(R.string.todo_card_cd_selected)
        val unselectedCd = stringResource(R.string.todo_card_cd_unselected)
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
            enabled = selected == null,
            modifier = Modifier
                .animateItem(
                    placementSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = IntOffset.VisibilityThreshold,
                    ),
                )
                .padding(bottom = UntangleTheme.dimens.space2)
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
                        when {
                            selected != null -> TodoContract.Intent.ToggleSelected(todo.id)
                            isSwipeOpen -> TodoContract.Intent.CloseSwipe
                            else -> TodoContract.Intent.EditTodo(todo.id)
                        },
                    )
                },
                selected = selected,
                expanded = todo.id !in home.collapsedIds,
                onToggleExpand = if (active && selected == null) {
                    { onIntent(TodoContract.Intent.ToggleExpand(todo.id)) }
                } else {
                    null
                },
                onToggleSubtask = if (active && selected == null) {
                    { subtask -> onIntent(TodoContract.Intent.ToggleSubtask(subtask)) }
                } else {
                    null
                },
                // 카드의 클릭 노드와 같은 노드여야 TalkBack이 동작을 읽는다.
                modifier = Modifier.semantics {
                    if (selected == null) {
                        customActions = listOf(moveDateAction, deleteAction)
                    } else {
                        stateDescription = if (selected) selectedCd else unselectedCd
                    }
                },
            )
        }
    }
}
