package com.untangle.feature.todo.presentation.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.todo.presentation.TODO_ITEM_TEST_TAG
import com.untangle.feature.todo.presentation.TodoContract

/**
 * The home list (#133): **one flat card list** — active cards (importance high→low, the DAO's
 * order) followed by the completed ones, 12dp apart. The #99 section headers (지금/이어서/나중에
 * 할 일 + 완료) are gone; the design mock renders the cards as a single uninterrupted stack.
 *
 * Active cards keep their full behaviour (check toggle, body tap → the edit/detail sheet #116 C-1,
 * inline subtask expand). Completed cards stay **check-only** — no card tap, no expand — preserving
 * the pre-#133 behaviour of the old 완료 section, which passed nothing but `onToggle`.
 */
internal fun LazyListScope.homeItems(
    state: TodoContract.State,
    onIntent: (TodoContract.Intent) -> Unit,
) {
    items(items = state.items, key = { it.id }) { todo ->
        val active = todo.status == TaskStatus.ACTIVE
        TodoCard(
            todo = todo,
            onToggle = { onIntent(TodoContract.Intent.ToggleDone(todo)) },
            onCardClick = if (active) {
                { onIntent(TodoContract.Intent.EditTodo(todo.id)) }
            } else {
                null
            },
            // Inverted state (#133): a card is expanded unless the user collapsed it.
            expanded = todo.id !in state.collapsedIds,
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
                .animateItem()
                .padding(bottom = UntangleTheme.dimens.space3)
                .testTag(TODO_ITEM_TEST_TAG),
        )
    }
}
