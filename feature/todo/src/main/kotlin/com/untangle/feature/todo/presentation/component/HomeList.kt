package com.untangle.feature.todo.presentation.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import com.untangle.core.designsystem.theme.UntangleTheme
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
    onIntent: (TodoContract.Intent) -> Unit,
) {
    items(items = home.items, key = { it.id }) { todo ->
        val active = todo.status == TaskStatus.ACTIVE
        TodoCard(
            todo = todo,
            onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
            completingIds = home.completingIds,
            // 완료한 카드도 연다 — 완료가 편집을 막을 이유가 없고, 시트가 제목·집중 시간·하위 작업을
            // 보여 주는 유일한 자리다.
            onCardClick = { onIntent(TodoContract.Intent.EditTodo(todo.id)) },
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
            modifier = Modifier
                .animateItem(
                    placementSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = IntOffset.VisibilityThreshold,
                    ),
                )
                .padding(bottom = UntangleTheme.dimens.space3)
                .testTag(TODO_ITEM_TEST_TAG),
        )
    }
}
