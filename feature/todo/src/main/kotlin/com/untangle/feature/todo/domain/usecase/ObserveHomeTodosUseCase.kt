package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class ObserveHomeTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<TodoHome> =
        repository.observeHomeTasks().map { home ->
            // 한 방출을 status로 가르므로 두 목록에 같은 id가 동시에 들어갈 수 없다.
            // partition은 순서를 보존한다 — active 블록·done 블록의 DAO 정렬이 그대로 살아난다.
            // 활성 블록만 알림 시각 축을 덧입힌다: 정렬이 안정적이라 시각 없는 행은 DAO 정렬
            // (중요도·sort_order)을 그대로 유지하고, 완료 블록은 뒤에 남는다.
            val (active, done) = home.partition { it.status == TaskStatus.ACTIVE }
            TodoHome(
                active = active.sortedWith(compareBy(nullsLast()) { it.remindAt }),
                done = done,
            )
        }
}
