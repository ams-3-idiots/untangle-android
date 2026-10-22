package com.untangle.feature.todo

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/** app의 시작 탭 판정이 읽는다. 완료한 할 일도 센다. */
class TodayTodos @Inject internal constructor(
    private val todoRepository: TodoRepository,
) {
    suspend fun exist(): Boolean = todoRepository.hasTodayTodos()
}
