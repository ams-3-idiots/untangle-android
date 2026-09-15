package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

internal sealed interface TodoHomeUiState {

    data object Loading : TodoHomeUiState

    data object Empty : TodoHomeUiState

    data class Success(
        val active: List<Todo>,
        val done: List<Todo>,
        val collapsedIds: Set<String> = emptySet(),
        val completingIds: Set<String> = emptySet(),
    ) : TodoHomeUiState {

        val completedCount: Int get() = done.size

        val totalCount: Int get() = active.size + done.size

        /**
         * `TodoCard`의 렌더 규칙(활성 + 펼침 + 미완료 자식)을 그대로 따라야 "화면에 보이는 하위 행 수"라는
         * 뜻이 유지된다 — 카드 렌더가 바뀌면 여기도 함께 바꾼다.
         */
        val subtaskVisibleCount: Int
            get() = active
                .filter { it.id !in collapsedIds }
                .sumOf { parent -> parent.subtasks.count { !it.isDone } }
    }
}

internal fun TodoHome.toUiState(
    collapsedIds: Set<String>,
    completingIds: Set<String>,
): TodoHomeUiState =
    if (active.isEmpty() && done.isEmpty()) {
        TodoHomeUiState.Empty
    } else {
        TodoHomeUiState.Success(
            active = active,
            done = done,
            collapsedIds = collapsedIds,
            completingIds = completingIds,
        )
    }
