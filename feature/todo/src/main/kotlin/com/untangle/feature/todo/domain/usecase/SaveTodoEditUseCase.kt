package com.untangle.feature.todo.domain.usecase

import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.TodoEditDraft
import com.untangle.feature.todo.domain.repository.TodoRepository
import javax.inject.Inject

/**
 * 시트를 연 시점의 초안([initial])과 비교해 **바뀐 것만** 쓴다 — 연 시점의 값을 그대로 되쓰면 손대지
 * 않은 필드의 `updated_at`이 흔들리고, 다른 경로로 바뀐 값을 되돌린다.
 *
 * 단일 코루틴 순차 실행이라 중간 실패는 일부 반영으로 남는다(Room 트랜잭션 없음).
 */
internal class SaveTodoEditUseCase @Inject constructor(
    private val repository: TodoRepository,
) {
    /** @return 알림 시각이 지난 시각이라 저장되지 않았으면 `true` — 나머지 필드는 그대로 커밋된다. */
    suspend operator fun invoke(initial: TodoEditDraft, draft: TodoEditDraft): Boolean {
        commitFields(initial, draft)
        commitSubtasks(initial, draft)
        return commitReminder(initial, draft)
    }

    private suspend fun commitReminder(initial: TodoEditDraft, draft: TodoEditDraft): Boolean {
        // 손대지 않은 알림을 다시 쓰면 지난 알림이 걸린 할 일의 제목만 고쳐도 거부 안내가 뜬다.
        if (draft.remindAt == initial.remindAt) return false
        return !repository.setRemindAt(initial.id, draft.remindAt)
    }

    private suspend fun commitFields(initial: TodoEditDraft, draft: TodoEditDraft) {
        // 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에 저장해도 이름이 사라지지 않는다.
        val title = draft.title.trim().ifEmpty { initial.title }
        val memo = draft.memo.normalizedMemo()
        if (title != initial.title || memo != initial.memo.normalizedMemo() ||
            draft.estimatedMinutes != initial.estimatedMinutes
        ) {
            repository.updateDetails(
                id = initial.id,
                title = title,
                memo = memo,
                estimatedMinutes = draft.estimatedMinutes,
            )
        }

        if (draft.isDone != initial.isDone) {
            repository.setStatus(initial.id, if (draft.isDone) TaskStatus.DONE else TaskStatus.ACTIVE)
        }
    }

    private suspend fun commitSubtasks(initial: TodoEditDraft, draft: TodoEditDraft) {
        val saved = initial.subtasks.mapNotNull { row -> row.remoteId?.let { it to row } }.toMap()
        val kept = draft.subtasks.mapNotNullTo(mutableSetOf()) { it.remoteId }

        (saved.keys - kept).forEach { repository.delete(it) }

        draft.subtasks.forEach { row ->
            val title = row.title.trim()
            val id = row.remoteId
            val stored = id?.let(saved::get)
            when {
                id != null && stored != null -> {
                    if (title.isNotEmpty() && title != stored.title) {
                        repository.updateTitle(id, title)
                    }
                    if (row.isDone != stored.isDone) {
                        repository.setStatus(id, if (row.isDone) TaskStatus.DONE else TaskStatus.ACTIVE)
                    }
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
                }
            }
        }
    }

    /** 비교는 양쪽 다 이 형태로 한다 — 한쪽만 정규화하면 메모 없는 할 일이 저장할 때마다 쓰인다. */
    private fun String.normalizedMemo(): String? = trim().takeIf(String::isNotEmpty)
}
