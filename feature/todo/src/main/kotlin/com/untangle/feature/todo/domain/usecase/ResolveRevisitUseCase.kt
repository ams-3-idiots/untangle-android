package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.RevisitRecord
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/** 반환 `null` = Skip(오늘 이미 봤음 / 이전 활동일 없음 / 그 날 기록 없음). */
internal class ResolveRevisitUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(): RevisitRecord? {
        if (repository.wasRevisitShownToday()) return null
        return repository.lastDayRecord()
    }
}
