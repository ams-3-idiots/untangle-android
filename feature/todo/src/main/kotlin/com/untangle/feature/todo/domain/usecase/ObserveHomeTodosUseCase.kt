package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * 홈 스냅샷 관찰 — 세 raw 스트림(active/done 부모 + flat 하위)을 `combine`하고 `groupBy(parentId)`로
 * 자식을 부모에 붙인다(조합은 여기 소유 — repository는 얇은 스트림 매퍼). 정렬은 DAO `CASE`.
 *
 * **오늘만 본다**: 두 부모 스트림은 논리적 오늘(`logicalTodayKey()` — 새벽 4시 경계) 배정분만 흘린다.
 * 하위 스트림엔 날짜 필터가 없다 — 부모가 걸러지면 `groupBy` 조인에서 자연히 떨어져 나간다.
 *
 * **알려진 한계**: `day`는 [invoke] 시점 1회 계산되어 그 [Flow]에 고정 — 앱을 켜 둔 채 새벽 4시를
 * 넘기면 다음 진입(구독 재생성)에야 반영된다. 살아 있는 시계를 흘리는 복잡도가 이득보다 커 허용.
 */
internal class ObserveHomeTodosUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<TodoHome> {
        val today = logicalTodayKey()
        return combine(
            repository.observeActiveTasks(today),
            repository.observeDoneTasks(today),
            repository.observeSubtasks(),
        ) { active, done, subs ->
            val byParent = subs.groupBy { it.parentId }
            TodoHome(
                active = active.map { it.copy(subtasks = byParent[it.id].orEmpty()) },
                done = done.map { it.copy(subtasks = byParent[it.id].orEmpty()) },
            )
        }
    }
}
