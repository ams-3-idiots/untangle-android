package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.repository.TodoRepository
import java.time.LocalTime
import javax.inject.Inject

/**
 * importance 파라미터가 없다 — 우선순위 UI가 없어 호출자가 표현할 수 없고 저장값은
 * [TodoRepository.add]가 고정한다. blank memo는 null로 정규화한다(빈 문자열 메모 금지).
 *
 * 시각이 거부돼도 할 일은 남긴다 — 적어둔 것을 통째로 버리는 손실이 더 크고, 알림은 시트를
 * 다시 열어 붙일 수 있다.
 */
internal class AddTodoUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(
        title: String,
        estimatedMinutes: Int?,
        memo: String? = null,
        remindAt: LocalTime? = null,
    ): AddedTodo {
        val id = repository.add(
            title = title.trim(),
            estimatedMinutes = estimatedMinutes,
            memo = memo?.trim()?.takeIf(String::isNotEmpty),
        )
        return AddedTodo(
            id = id,
            isReminderRejected = remindAt != null && !repository.setRemindAt(id, remindAt),
        )
    }
}

/** @param isReminderRejected 알림 시각이 지난 시각이라 저장되지 않았으면 `true`. */
internal data class AddedTodo(val id: String, val isReminderRejected: Boolean)
