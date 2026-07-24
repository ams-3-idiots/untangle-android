package com.untangle.feature.todo.domain.model.todo

/**
 * 홈 화면 스냅샷([com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]가 조립) —
 * [active]는 DAO 중요도 high→low 정렬 그대로. 보관은 홈 집계에 없다(별도 보관함 페이지).
 */
internal data class TodoHome(
    val active: List<Todo> = emptyList(),
    val done: List<Todo> = emptyList(),
)
