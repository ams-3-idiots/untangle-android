package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Revisit을 닫으며(CTA 탭) 하루 리셋을 확정한다 (#141).
 *
 * 두 단계이고 **순서가 계약이다**:
 *  1. 지난 날짜에 배정된 채 남아 있는 활성 할 일을 일괄 **보관**([TodoRepository.archiveStaleActive])
 *  2. 오늘(논리 날짜)을 **표시 이력**으로 기록([TodoRepository.setLastRevisitDay])
 *
 * 1이 실패하면(예외) 2에 도달하지 못하므로 표시 이력도 남지 않는다 → 다음 진입에서 Revisit이 다시
 * 뜨고 보관을 재시도한다. 순서를 뒤집으면 "이력은 남았는데 지난 할 일은 활성인 채 홈에 섞여 있는"
 * 상태로 굳어 복구 경로가 사라진다.
 *
 * 보관은 삭제가 아니라서(soft, status='archived') 사용자는 보관함에서 언제든 되살릴 수 있다.
 */
internal class CloseRevisitUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke() {
        val today = logicalTodayKey()
        repository.archiveStaleActive(today)
        repository.setLastRevisitDay(today)
    }
}
