package com.untangle.feature.plan.domain.usecase

import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.repository.PlanRepository
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/**
 * 시트를 연 시점의 값([origin])과 비교해 **바뀐 것만** 쓴다 — 연 시점의 값을 그대로 되쓰면 손대지
 * 않은 필드의 `updated_at`이 흔들리고, 다른 경로로 바뀐 값을 되돌린다.
 * 쓰기 전에 행을 다시 읽어 지워졌거나 보관됐으면 아무것도 쓰지 않고 null이다. 중간 실패는 일부 반영으로 남는다.
 */
internal class SavePlanEditUseCase @Inject constructor(
    private val repository: PlanRepository,
) {
    suspend operator fun invoke(origin: PlanTaskDetail, draft: PlanTaskDetail): SavedPlanEdit? {
        val current = repository.getTaskDetail(origin.id) ?: return null
        val fields = commitFields(origin, current, draft)
        val day = if (draft.plannedFor != origin.plannedFor) draft.plannedFor else current.plannedFor
        // 날짜 없는 할 일에는 시작 시각·알림을 두지 않는다 — 다시 읽은 행에 남은 값도 함께 비운다.
        val startTime = when {
            day == null -> null
            draft.startTime != origin.startTime -> draft.startTime
            else -> current.startTime
        }
        val remindAt = when {
            day == null -> null
            draft.remindAt != origin.remindAt -> draft.remindAt
            else -> current.remindAt
        }
        // commitFields 뒤여야 한다 — 완료 전이는 옮기기 전의 planned_for를 조건으로 쓴다.
        val isReminderRejected = commitSchedule(current, day, startTime, remindAt)
        // commitSchedule 뒤여야 한다 — 새 하위 할 일은 옮긴 뒤의 부모 날짜를 받는다(날짜를 지웠으면 논리적 오늘).
        val subtasks = commitSubtasks(origin, draft)
        // 돌려줄 때는 다시 읽은 값이 아니라 초안 값이다 — 손대지 않은 칸은 origin과 같아, 다른 경로가 바꾼 알림이 계측에서 사용자 편집으로 잡히지 않는다.
        return SavedPlanEdit(
            task = fields.copy(
                subtasks = subtasks,
                plannedFor = draft.plannedFor,
                startTime = draft.startTime,
                remindAt = if (isReminderRejected) null else draft.remindAt,
            ),
            isReminderRejected = isReminderRejected,
        )
    }

    private suspend fun commitSchedule(
        current: PlanTaskDetail,
        day: LocalDate?,
        startTime: LocalTime?,
        remindAt: Instant?,
    ): Boolean {
        val unchanged = day == current.plannedFor && startTime == current.startTime && remindAt == current.remindAt
        if (unchanged) return false
        return !repository.setSchedule(current.id, day, startTime, remindAt)
    }

    private suspend fun commitFields(
        origin: PlanTaskDetail,
        current: PlanTaskDetail,
        draft: PlanTaskDetail,
    ): PlanTaskDetail {
        // 빈 제목은 마지막 저장 제목으로 폴백 — 제목을 지우던 중에 저장해도 이름이 사라지지 않는다.
        val title = draft.title.trim().ifEmpty { origin.title }
        val memo = draft.memo.normalizedMemo()
        val detailsChanged = title != origin.title || memo != origin.memo.normalizedMemo() ||
            draft.estimatedMinutes != origin.estimatedMinutes
        if (detailsChanged) {
            repository.updateTaskDetails(
                id = origin.id,
                title = title,
                memo = memo,
                estimatedMinutes = draft.estimatedMinutes,
            )
        }

        // 날짜 조건은 방금 읽은 배정일이다 — 시트가 열려 있는 사이 옮겨진 행도 전이가 걸린다.
        val isDoneWritten = draft.isDone != origin.isDone &&
            current.plannedFor?.let { repository.setTaskDone(origin.id, it, draft.isDone) } == true
        return origin.copy(
            title = if (detailsChanged) title else origin.title,
            memo = if (detailsChanged) memo else origin.memo,
            estimatedMinutes = if (detailsChanged) draft.estimatedMinutes else origin.estimatedMinutes,
            isDone = if (isDoneWritten) draft.isDone else origin.isDone,
        )
    }

    private suspend fun commitSubtasks(origin: PlanTaskDetail, draft: PlanTaskDetail): List<PlanSubtask> {
        val saved = origin.subtasks.associateBy { it.id }
        val kept = draft.subtasks.mapTo(mutableSetOf()) { it.id }

        (saved.keys - kept).forEach { repository.delete(it) }

        val committed = draft.subtasks.mapNotNull { row ->
            val title = row.title.trim()
            val stored = saved[row.id]
            when {
                stored != null -> {
                    if (title.isNotEmpty() && title != stored.title) {
                        repository.updateSubtaskTitle(row.id, title)
                    }
                    if (row.isDone != stored.isDone) {
                        repository.setSubtaskDone(row.id, row.isDone)
                    }
                    stored.copy(title = title.ifEmpty { stored.title }, isDone = row.isDone)
                }
                // 제목 없는 신규 행은 커밋하지 않는다 — 이름 없는 하위 할 일은 목록에서 지울 수도 없다.
                title.isNotEmpty() -> {
                    // 하위 할 일은 자기 estimate 없이 들어간다 — 시간 프리셋은 최상위 전용이다.
                    val newId = repository.addSubtask(origin.id, title)
                    if (newId == null) {
                        null
                    } else {
                        if (row.isDone) repository.setSubtaskDone(newId, true)
                        row.copy(id = newId, title = title, estimatedMinutes = null)
                    }
                }
                else -> null
            }
        }
        // 새 행은 `addSubtask`가 끝 슬롯에 넣는다 — 그 자리와 다른 순서일 때만 다시 늘어놓는다.
        val ids = committed.map { it.id }
        val appendedOrder = origin.subtasks.map { it.id }.filter { it in kept } + ids.filterNot { it in saved }
        if (ids != appendedOrder) repository.reorder(ids)
        return committed
    }

    /** 비교는 양쪽 다 이 형태로 한다 — 한쪽만 정규화하면 메모 없는 할 일이 저장할 때마다 쓰인다. */
    private fun String?.normalizedMemo(): String? = this?.trim()?.takeIf(String::isNotEmpty)
}

/** [task]의 isDone은 쓰기가 성공했을 때만 초안을 따르고, [isReminderRejected]면 알림은 비어 있다. */
internal data class SavedPlanEdit(val task: PlanTaskDetail, val isReminderRejected: Boolean)
