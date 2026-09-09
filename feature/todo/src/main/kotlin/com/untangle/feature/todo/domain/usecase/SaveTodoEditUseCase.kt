package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoEditDraft
import com.untangle.feature.todo.domain.model.todo.toReminderTime
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 원본 스냅샷과 초안을 비교해 **바뀐 것만** 쓴다 — 시트가 연 시점의 값을 그대로 되쓰면 손대지 않은
 * 필드의 `updated_at`이 흔들리고, 다른 경로로 바뀐 값을 되돌린다.
 *
 * 단일 코루틴 순차 실행이라 중간 실패는 일부 반영으로 남는다(Room 트랜잭션 없음).
 */
internal class SaveTodoEditUseCase @Inject constructor(
    private val repository: TodoRepository,
    private val updateTodo: UpdateTodoUseCase,
    private val toggleTodo: ToggleTodoUseCase,
    private val setReminder: SetTodoReminderUseCase,
) {
    /** @return 알림 시각이 지난 시각이라 저장되지 않았으면 `true` — 나머지 필드는 그대로 커밋된다. */
    suspend operator fun invoke(origin: Todo, draft: TodoEditDraft): Boolean {
        commitFields(origin, draft)
        commitSubtasks(origin, draft)
        return commitReminder(origin, draft)
    }

    private suspend fun commitReminder(origin: Todo, draft: TodoEditDraft): Boolean {
        if (draft.remindAt == origin.remindAt?.toReminderTime()) return false
        return !setReminder(origin.id, draft.remindAt)
    }

    private suspend fun commitFields(origin: Todo, draft: TodoEditDraft) {
        // 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에 저장해도 이름이 사라지지 않는다.
        val title = draft.title.trim().ifEmpty { origin.title }
        val memo = draft.memo.trim().takeIf(String::isNotEmpty)
        if (title != origin.title || memo != origin.memo || draft.estimatedMinutes != origin.estimatedMinutes) {
            updateTodo(
                id = origin.id,
                title = title,
                memo = memo,
                estimatedMinutes = draft.estimatedMinutes,
            )
        }

        val originDone = origin.status == TaskStatus.DONE
        if (draft.isDone != originDone) {
            toggleTodo(origin.id, currentlyDone = originDone)
        }
    }

    private suspend fun commitSubtasks(origin: Todo, draft: TodoEditDraft) {
        val saved = origin.subtasks.associateBy { it.id }
        val kept = draft.subtasks.mapNotNullTo(mutableSetOf()) { it.remoteId }

        origin.subtasks.forEach { row ->
            if (row.id !in kept) repository.delete(row.id)
        }

        draft.subtasks.forEach { row ->
            val title = row.title.trim()
            val stored = row.remoteId?.let(saved::get)
            when {
                stored != null -> {
                    if (title.isNotEmpty() && title != stored.title) {
                        repository.updateTitle(stored.id, title)
                    }
                    if (row.isDone != stored.isDone) {
                        toggleTodo(stored.id, currentlyDone = stored.isDone)
                    }
                }
                // 제목 없는 신규 행은 커밋하지 않는다 — 이름 없는 하위작업은 목록에서 지울 수도 없다.
                title.isNotEmpty() -> {
                    // 하위작업은 체크오프 스텝이라 자기 estimate 없이 들어간다 — 시간 프리셋은
                    // 최상위 전용 어포던스다.
                    val id = repository.add(
                        title = title,
                        estimatedMinutes = null,
                        parentId = origin.id,
                    )
                    if (row.isDone) toggleTodo(id, currentlyDone = false)
                }
            }
        }
    }
}
