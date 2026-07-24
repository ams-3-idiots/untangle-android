package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Revisit 종료(CTA) — 하루 리셋 확정. **순서가 계약**: ① 지난 활성 일괄 보관 → ② 오늘을 표시 이력으로
 * 기록. ①이 실패하면 ②에 도달하지 못해 다음 진입에 다시 뜨고 보관을 재시도한다 — 뒤집으면 "이력은
 * 남았는데 지난 할 일은 활성인 채 홈에 섞인" 상태로 굳어 복구 경로가 사라진다. 보관은 삭제가 아니라
 * 보관함에서 되살릴 수 있다.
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
