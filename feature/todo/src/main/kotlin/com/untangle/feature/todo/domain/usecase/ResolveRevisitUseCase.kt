package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Revisit 표시 판정 — 반환 `null` = Skip: ① 오늘(논리 날짜) 이미 봤음 ② 이전 활동일 없음 ③ 그 날
 * 기록 없음. ②·③은 [TodoRepository.lastDayRecord]가 한 번에 판정한다 — 둘 다 "보여줄 게 없다"라
 * 호출부가 구분할 이유가 없다. "오늘"은 [logicalTodayKey](새벽 4시 경계 — 02시는 아직 어제).
 *
 * 표시 이력은 **1회 스냅샷**([first])으로 읽는다 — 계속 구독하면 [CloseRevisitUseCase]의 기록이
 * 곧바로 되먹임되어 화면이 스스로 닫힌다.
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
