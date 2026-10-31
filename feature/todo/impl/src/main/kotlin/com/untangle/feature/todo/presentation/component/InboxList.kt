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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.shadow
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.R
import com.untangle.feature.todo.presentation.TODO_ITEM_TEST_TAG
import com.untangle.feature.todo.presentation.contract.TodoContract
import com.untangle.feature.todo.presentation.contract.state.TodoCardUiState
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState

/**
 * 완료 자리로의 하단 이동은 지연 커밋의 결실이라 명시 스프링 `placementSpec`으로 애니메이트한다 —
 * `animateItem` 기본 tween은 눈에 잘 안 띈다.
 *
 * @param cards 그릴 행과 순서. 끄는 동안 화면이 바꾼 순서라 [inbox]의 순서와 다를 수 있다.
 * @param onDragStopped 활성 카드를 길게 눌러 끌어 놓았을 때 부른다. 완료 카드는 끌지도, 그 자리로 놓지도 못한다.
 */
internal fun LazyListScope.inboxItems(
    inbox: TodoInboxUiState.Success,
    cards: List<TodoCardUiState>,
    reorderState: ReorderableLazyListState,
    onDragStopped: () -> Unit,
    swipeOpenId: String?,
    selectedIds: Set<String>?,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    // 체크 지연 중인 행은 아직 active라 숨김 중에도 보인다 — 커밋 재방출로 done이 되면 사라진다.
    // 람다는 id만 붙잡는다 — 재방출마다 새로 생기는 도메인 객체를 붙잡으면 카드가 매번 다시 그려진다.
    items(items = cards, key = { it.id }) { card ->
        val todoId = card.id
        val active = card.active
        val selected = selectedIds?.let { todoId in it }
        val selectedCd = stringResource(R.string.todo_card_cd_selected)
        val unselectedCd = stringResource(R.string.todo_card_cd_unselected)
        val isSwipeOpen = swipeOpenId == todoId
        val moveDateAction = CustomAccessibilityAction(stringResource(R.string.todo_card_action_move_date)) {
            onIntent(TodoContract.Intent.OpenDateSheet(todoId))
            true
        }
        val deleteAction = CustomAccessibilityAction(stringResource(R.string.todo_delete)) {
            onIntent(TodoContract.Intent.SwipeDelete(todoId))
            true
        }
        ReorderableItem(
            state = reorderState,
            key = todoId,
            enabled = active,
            animateItemModifier = Modifier.animateItem(
                placementSpec = spring(
                    stiffness = Spring.StiffnessMediumLow,
                    visibilityThreshold = IntOffset.VisibilityThreshold,
                ),
            ),
        ) { isDragging ->
            TodoSwipeBox(
                open = isSwipeOpen,
                onOpen = { onIntent(TodoContract.Intent.OpenSwipe(todoId)) },
                onClose = { onIntent(TodoContract.Intent.CloseSwipe) },
                onMoveDate = { onIntent(TodoContract.Intent.OpenDateSheet(todoId)) },
                onDelete = { onIntent(TodoContract.Intent.SwipeDelete(todoId)) },
                enabled = selected == null,
                modifier = Modifier
                    .padding(bottom = UntangleTheme.dimens.space2)
                    .longPressDraggableHandle(
                        enabled = active && selected == null && !isSwipeOpen,
                        onDragStopped = onDragStopped,
                    )
                    .shadow(if (isDragging) UntangleTheme.dimens.cardElevation else 0.dp, UntangleTheme.shapes.card)
                    .testTag(TODO_ITEM_TEST_TAG),
            ) {
                TodoCard(
                    card = card,
                    onToggle = { onIntent(TodoContract.Intent.ToggleDone(todoId)) },
                    // 완료한 카드도 연다 — 완료가 편집을 막을 이유가 없고, 시트가 제목·집중 시간·하위 작업을
                    // 보여 주는 유일한 자리다.
                    onCardClick = {
                        onIntent(
                            when {
                                selected != null -> TodoContract.Intent.ToggleSelected(todoId)
                                isSwipeOpen -> TodoContract.Intent.CloseSwipe
                                else -> TodoContract.Intent.EditTodo(todoId)
                            },
                        )
                    },
                    selected = selected,
                    expanded = todoId !in inbox.collapsedIds,
                    onToggleExpand = if (active && selected == null) {
                        { onIntent(TodoContract.Intent.ToggleExpand(todoId)) }
                    } else {
                        null
                    },
                    onToggleSubtask = if (active && selected == null) {
                        { subtaskId -> onIntent(TodoContract.Intent.ToggleSubtask(subtaskId)) }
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
}
