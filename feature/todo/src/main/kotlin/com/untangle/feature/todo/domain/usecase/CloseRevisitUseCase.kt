package com.untangle.feature.todo.domain.usecase

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.logTaskStatusChanged
import javax.inject.Inject

/**
 * Revisit 종료(CTA) — 하루 리셋 확정. **순서가 계약**: ① 지난 활성 일괄 보관 → ② 오늘을 표시 이력으로
 * 기록. ①이 실패하면 ②에 도달하지 못해 다음 진입에 다시 뜨고 보관을 재시도한다 — 뒤집으면 "이력은
 * 남았는데 지난 할 일은 활성인 채 홈에 섞인" 상태로 굳어 복구 경로가 사라진다. 보관은 삭제가 아니라
 * 보관함에서 되살릴 수 있다.
 *
 * 계측은 그 계약 **바깥**에 둔다: 대상 조회는 ① 앞에서(보관 뒤엔 어떤 행이었는지 알 수 없다), 발화는
 * ② 뒤에서 하고 둘 다 예외를 격리한다 — 로그를 남기려다 리셋을 못 끝내거나 재시도 경로를 막는 일이
 * 없어야 한다. 단 **취소는 격리하지 않는다**: 취소를 실패로 접으면 스코프가 사라진 뒤에도 남은
 * 단계가 이어져 순서 계약이 어긋난 채 굳는다.
 */
internal class CloseRevisitUseCase @Inject constructor(
    private val repository: TodoRepository,
    private val analytics: AnalyticsHelper,
) {
    suspend operator fun invoke() {
        val today = logicalTodayKey()
        val reset = runCatchingCancellable { repository.staleActive(today) }.getOrDefault(emptyList())

        repository.archiveStaleActive(today)
        repository.setLastRevisitDay(today)

        runCatchingCancellable {
            reset.forEach { todo ->
                analytics.logTaskStatusChanged(
                    taskId = todo.id,
                    // 리셋 대상은 최상위 행뿐이다 — 하위는 부모를 따라간다.
                    parentId = null,
                    from = todo.status,
                    to = TaskStatus.ARCHIVED,
                    sizeAtCreation = todo.estimatedMinutes,
                    subtaskCount = todo.subtasks.size,
                    completedSubtasks = todo.subtasks.count { it.isDone },
                    resetDate = today,
                )
            }
        }
    }
}
