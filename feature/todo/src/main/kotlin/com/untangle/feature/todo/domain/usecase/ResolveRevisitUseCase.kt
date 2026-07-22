package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Revisit을 보여줄지 판정한다 (#141). 반환 `null` = **표시하지 않음(Skip)** — 홈으로 바로 간다.
 *
 * 판정 순서:
 *  1. 오늘(논리 날짜) 이미 보여줬으면 → `null`
 *  2. 오늘 이전의 마지막 활동일이 없으면(첫 사용) → `null`
 *  3. 그 날 기록이 비었으면 → `null`
 *  4. 아니면 [RevisitRecord]
 *
 * 2·3은 [TodoRepository.lastDayRecord]가 한 번에 판정한다(둘 다 "보여줄 게 없다"의 두 형태라
 * 호출부에서 구분할 이유가 없다). "오늘"의 기준은 [logicalTodayKey] — 자정이 아니라 **새벽 4시**
 * 경계라, 새벽 2시에 앱을 켜면 아직 어제로 친다.
 *
 * 표시 이력은 [TodoRepository.observeLastRevisitDay]의 **1회 스냅샷**([first])으로 읽는다 — 판정은
 * 진입 시점 한 번이면 되고, 계속 구독하면 [CloseRevisitUseCase]의 기록이 곧바로 되먹임되어 화면이
 * 스스로 닫히는 형태가 되기 때문이다.
 */
internal class ResolveRevisitUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(): RevisitRecord? {
        val today = logicalTodayKey()
        if (repository.observeLastRevisitDay().first() == today) return null
        return repository.lastDayRecord(today)
    }
}
