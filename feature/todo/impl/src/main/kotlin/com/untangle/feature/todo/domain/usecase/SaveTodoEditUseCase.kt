package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 시트를 연 시점의 값([initial])과 비교해 **바뀐 것만** 쓴다 — 연 시점의 값을 그대로 되쓰면 손대지
 * 않은 필드의 `updated_at`이 흔들리고, 다른 경로로 바뀐 값을 되돌린다.
 *
 * 단일 코루틴 순차 실행이라 중간 실패는 일부 반영으로 남는다(Room 트랜잭션 없음).
 */
internal class SaveTodoEditUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(initial: Todo, draft: Todo): Todo {
        val fields = commitFields(initial, draft)
        val subtasks = commitSubtasks(initial, draft)
        val isReminderRejected = commitSchedule(initial, draft)
        return fields.copy(
            subtasks = subtasks,
            plannedFor = draft.plannedFor,
            startTime = draft.startTime,
            remindAt = if (isReminderRejected) null else draft.remindAt,
        )
    }

    /** 날짜·시작 시각·알림은 셋 중 하나만 바뀌어도 함께 한 번에 쓴다 — 나눠 쓰면 어긋난 조합이 서버로 올라간다. */
    private suspend fun commitSchedule(initial: Todo, draft: Todo): Boolean {
        if (draft.plannedFor == initial.plannedFor && draft.startTime == initial.startTime &&
            draft.remindAt == initial.remindAt
        ) {
            return false
        }
        val rejected = repository.setSchedules(draft.plannedFor, draft.startTime, mapOf(initial.id to draft.remindAt))
        return initial.id in rejected
    }

    private suspend fun commitFields(initial: Todo, draft: Todo): Todo {
        // 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에 저장해도 이름이 사라지지 않는다.
        val title = draft.title.trim().ifEmpty { initial.title }
        val memo = draft.memo.normalizedMemo()
        val detailsChanged = title != initial.title || memo != initial.memo.normalizedMemo() ||
            draft.estimatedMinutes != initial.estimatedMinutes
        if (detailsChanged) {
            repository.updateDetails(
                id = initial.id,
                title = title,
                memo = memo,
                estimatedMinutes = draft.estimatedMinutes,
            )
        }

        if (draft.status != initial.status) {
            repository.setStatus(initial.id, draft.status)
        }
        return initial.copy(
            title = if (detailsChanged) title else initial.title,
            memo = if (detailsChanged) memo else initial.memo,
            estimatedMinutes = if (detailsChanged) draft.estimatedMinutes else initial.estimatedMinutes,
            status = draft.status,
        )
    }

    private suspend fun commitSubtasks(initial: Todo, draft: Todo): List<Subtask> {
        val saved = initial.subtasks.associateBy { it.id }
        val kept = draft.subtasks.mapTo(mutableSetOf()) { it.id }

        (saved.keys - kept).forEach { repository.delete(it) }

        val committed = draft.subtasks.mapNotNull { row ->
            val title = row.title.trim()
            val stored = saved[row.id]
            when {
                stored != null -> {
                    if (title.isNotEmpty() && title != stored.title) {
                        repository.updateTitle(row.id, title)
                    }
                    if (row.isDone != stored.isDone) {
                        repository.setStatus(row.id, if (row.isDone) TaskStatus.DONE else TaskStatus.ACTIVE)
                    }
                    stored.copy(title = title.ifEmpty { stored.title }, isDone = row.isDone)
                }
                // 제목 없는 신규 행은 커밋하지 않는다 — 이름 없는 하위작업은 목록에서 지울 수도 없다.
                title.isNotEmpty() -> {
                    // 하위작업은 체크오프 스텝이라 자기 estimate 없이 들어간다 — 시간 프리셋은
                    // 최상위 전용 어포던스다.
                    val newId = repository.add(
                        title = title,
                        estimatedMinutes = null,
                        parentId = initial.id,
                    )
                    if (row.isDone) repository.setStatus(newId, TaskStatus.DONE)
                    row.copy(id = newId, title = title, parentId = initial.id, estimatedMinutes = null)
                }
                else -> null
            }
        }
        // 새 행은 `add`가 끝 슬롯에 넣는다 — 그 자리와 다른 순서일 때만 다시 늘어놓는다.
        val ids = committed.map { it.id }
        val appendedOrder = initial.subtasks.map { it.id }.filter { it in kept } + ids.filterNot { it in saved }
        if (ids != appendedOrder) repository.reorder(ids)
        return committed
    }

    /** 비교는 양쪽 다 이 형태로 한다 — 한쪽만 정규화하면 메모 없는 할 일이 저장할 때마다 쓰인다. */
    private fun String?.normalizedMemo(): String? = this?.trim()?.takeIf(String::isNotEmpty)
}
