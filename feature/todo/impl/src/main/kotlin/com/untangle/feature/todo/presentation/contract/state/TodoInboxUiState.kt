package com.untangle.feature.todo.presentation.contract.state

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import java.time.Instant

internal sealed interface TodoInboxUiState {

    data object Loading : TodoInboxUiState

    data object Empty : TodoInboxUiState

    data class Success(
        val active: List<Todo>,
        val done: List<Todo>,
        val collapsedIds: Set<String> = emptySet(),
        val completingIds: Set<String> = emptySet(),
    ) : TodoInboxUiState {

        val items: List<Todo> = active + done

        val totalCount: Int get() = items.size

        private val cards: List<TodoCardUiState> = items.map { it.toCardUiState(completingIds) }

        /** 목록이 그리는 행의 정본 — 선택 모드의 대상도 이 안에서만 고른다. */
        fun visibleItems(doneHidden: Boolean): List<Todo> = if (doneHidden) active else items

        /** [visibleItems]와 같은 행·순서다. */
        fun visibleCards(doneHidden: Boolean): List<TodoCardUiState> = if (doneHidden) cards.take(active.size) else cards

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

internal fun List<Todo>.toUiState(
    collapsedIds: Set<String>,
    completingIds: Set<String>,
): TodoInboxUiState {
    if (isEmpty()) return TodoInboxUiState.Empty
    // 알림 시각 정렬을 SQL로 내리지 않는다 — `remind_at`은 서버가 보낸 문자열 그대로 저장돼 문자열 순서가 시간순을 보장하지 않는다.
    val (active, done) = partition { it.status == TaskStatus.ACTIVE }
    return TodoInboxUiState.Success(
        active = active.sortedWith(compareBy(nullsLast()) { it.remindAt }),
        done = done.recentlyCompletedFirst { it.completedAt },
        collapsedIds = collapsedIds,
        completingIds = completingIds,
    )
}

/**
 * 완료한 행의 순서 정본 — Inbox 목록과 수정 시트의 하위 작업이 함께 쓴다(타이머 화면도 자기 모듈에서
 * 같은 기준을 쓴다). 완료 시각이 없는 행은 순서를 판정할 근거가 없어 맨 아래로 간다.
 */
internal fun <T> List<T>.recentlyCompletedFirst(completedAt: (T) -> Instant?): List<T> =
    sortedWith(compareByDescending(nullsFirst()) { completedAt(it) })
