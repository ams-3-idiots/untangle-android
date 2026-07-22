package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * Manually adds a todo from the "할 일 입력" sheet (TEA-295, spec §2/§4/§4-C ③). There is no
 * importance parameter any more: **우선순위 UI가 은퇴해(#138)** the add sheet no longer offers a
 * picker, so no caller can express one — the stored value is fixed by the repository
 * ([TodoRepository.add] writes `Importance.LOW`, the previous 미지정 기본값). The column itself stays
 * (모바일 공동 스키마) for AI/서버가 채우는 값. The title is trimmed defensively; the blank case is
 * already filtered by `UntangleInputBar` before it reaches here. An optional [memo] is normalised
 * the same way [UpdateTodoUseCase] does — trimmed, and a blank memo stored as `null` (no
 * empty-string memos).
 *
 * Returns the new row's generated UUID id (#95) so the add sheet's [⋯] handoff can immediately
 * open the edit sheet for the just-inserted todo (§4-C ③).
 */
internal class AddTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        title: String,
        estimatedMinutes: Int?,
        memo: String? = null,
    ): String =
        repository.add(
            title = title.trim(),
            estimatedMinutes = estimatedMinutes,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
        )
}
