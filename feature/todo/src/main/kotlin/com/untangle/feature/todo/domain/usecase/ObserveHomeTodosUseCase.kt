package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * 하위 스트림엔 날짜 필터가 없다 — 부모가 걸러지면 `groupBy` 조인에서 자연히 떨어져 나간다.
 *
 * **알려진 한계**: `day`는 [invoke] 시점 1회 계산되어 그 [Flow]에 고정된다 — 앱을 켜 둔 채 새벽
 * 4시를 넘기면 다음 진입(구독 재생성)에야 반영된다. 살아 있는 시계를 흘리는 복잡도가 이득보다 커 허용.
 */
internal class ObserveHomeTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<TodoHome> {
        val today = logicalTodayKey()
        return combine(
            repository.observeHomeTasks(today),
            repository.observeSubtasks(),
        ) { home, subs ->
            val byParent = subs.groupBy { it.parentId }
            // 한 방출을 status로 가르므로 두 목록에 같은 id가 동시에 들어갈 수 없다.
            // partition은 순서를 보존한다 — active 블록·done 블록의 DAO 정렬이 그대로 살아난다.
            // 활성 블록만 알림 시각 축을 덧입힌다: 정렬이 안정적이라 시각 없는 행은 DAO 정렬
            // (중요도·sort_order)을 그대로 유지하고, 완료 블록은 뒤에 남는다.
            val (active, done) = home.partition { it.status == TaskStatus.ACTIVE }
            TodoHome(
                active = active
                    .sortedWith(compareBy(nullsLast()) { it.remindAt })
                    .map { it.copy(subtasks = byParent[it.id].orEmpty()) },
                done = done.map { it.copy(subtasks = byParent[it.id].orEmpty()) },
            )
        }
    }
}
