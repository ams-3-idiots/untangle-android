package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * 반환 `null` = Skip(오늘 이미 봤음 / 이전 활동일 없음 / 그 날 기록 없음).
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
