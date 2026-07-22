package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Observes the home screen's two parent sections + each parent's subtasks (TEA-295, spec §3). The
 * join moved here from the repository in #108: it `combine`s the three raw streams (active parents /
 * done parents / the flat subtask stream) and attaches each parent's children by id — the
 * repository stays a thin stream-mapper. Groups the flat subtask stream once (`groupBy` parentId)
 * so both sections share the same lookup. The high→low active ordering is still the DAO's `CASE`;
 * presentation renders [TodoHome.active] then [TodoHome.done] as one flat list (#133 — the earlier
 * three importance sections are gone). Testable without UI.
 *
 * **오늘만 본다 (#141)**: 두 부모 스트림은 논리적 오늘(`logicalTodayKey()` — 새벽 4시 경계)에
 * 배정된(`planned_for`) 행만 흘린다. 어제 못 끝낸 할 일은 홈에서 사라지고(보관은 Revisit의
 * `CloseRevisitUseCase`가 수행) 보관함에서 되살릴 수 있다. 하위작업 스트림엔 날짜 필터가 없다 —
 * 부모가 이미 걸러졌으므로 `groupBy` 조인에서 자연히 떨어져 나간다.
 *
 * **알려진 한계**: `day`는 [invoke] 호출 시점에 한 번 계산되어 그 [Flow]에 고정된다. 앱을 켜 둔 채
 * 새벽 4시를 넘기면 홈이 그 자리에서 즉시 갱신되지 않고 **다음 진입(구독 재생성)에 반영**된다.
 * 허용된 동작이다 — 자정 넘겨 앱을 켜 둔 채로 두는 경우가 드물고, 살아 있는 시계를 흘리려면
 * (`flatMapLatest`로 tick을 곱하는) 복잡도가 이득보다 크다.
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
