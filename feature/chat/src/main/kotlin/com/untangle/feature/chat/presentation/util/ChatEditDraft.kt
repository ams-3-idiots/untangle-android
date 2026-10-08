package com.untangle.feature.chat.presentation.util

import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.toPlannedTimeKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.ui.component.minutesBefore
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

// 일정 규칙(reminderInterval·withSchedule·withReminderBefore·moveTo)은 feature:plan의 EditSchedule.kt 사본이다 —
// feature 간 의존이 금지라 복제하고, 한쪽을 고치면 다른 쪽도 같이 고친다.
internal data class ChatEditDraft(
    val title: String,
    val memo: String,
    val minutes: Int?,
    val plannedFor: LocalDate?,
    // plannedFor가 null이면 항상 null이다.
    val startTime: LocalTime?,
    val remindAt: Instant?,
    val subtasks: List<SubtaskUiState>,
)

internal fun TaskUiState.toEditDraft(subtasks: List<SubtaskUiState>): ChatEditDraft {
    val day = plannedFor.toPlannedDateOrNull()
    return ChatEditDraft(
        title = title,
        memo = description,
        minutes = estimatedMinutes,
        plannedFor = day,
        startTime = plannedTime.takeIf { day != null }.toPlannedTimeOrNull(),
        remindAt = remindAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        subtasks = subtasks,
    )
}

/**
 * 날짜·시각·알림은 파싱한 원본과 같으면 [origin]의 원문을 그대로 둔다 — 서버가 준 모양(초 단위 등)을
 * 다시 쓰면 손대지 않은 칸이 바뀐 것으로 읽힌다. 파싱할 수 없던 원문은 null로 정리된다.
 */
internal fun ChatEditDraft.applyTo(origin: TaskUiState): TaskUiState {
    val base = origin.toEditDraft(emptyList())
    val date = plannedFor?.let {
        if (it == base.plannedFor) origin.plannedFor else it.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
    val time = startTime?.let { if (it == base.startTime) origin.plannedTime else it.toPlannedTimeKey() }
    val remind = remindAt?.let { if (it == base.remindAt) origin.remindAt else it.toUtcIsoMillis() }
    return origin.copy(
        title = title,
        description = memo,
        estimatedMinutes = minutes,
        plannedFor = date,
        plannedTime = time.takeIf { date != null },
        remindAt = remind,
    )
}

private fun ChatEditDraft.startInstant(): Instant? {
    val day = plannedFor ?: return null
    val start = startTime ?: return null
    return day.atWallClock(start)
}

internal fun ChatEditDraft.reminderInterval(): Int? {
    val start = startInstant() ?: return null
    val remind = remindAt ?: return null
    return minutesBefore(start, remind)
}

/**
 * [remindBeforeMinutes]가 옮기기 전의 간격과 같으면 알림을 손대지 않은 것이라 일정을 따라 옮긴 값(초 포함)을 둔다.
 * 옮긴 뒤의 간격과 비교하면 시작 시각 없이 걸린 알림이 시작 시각을 얻는 순간 지워진다.
 */
internal fun ChatEditDraft.withSchedule(
    day: LocalDate,
    startTime: LocalTime?,
    remindBeforeMinutes: Int?,
): ChatEditDraft {
    val moved = moveTo(day, startTime)
    return if (remindBeforeMinutes == reminderInterval()) moved else moved.withReminderBefore(remindBeforeMinutes)
}

internal fun ChatEditDraft.withStartTime(time: LocalTime?, today: LocalDate): ChatEditDraft =
    withSchedule(plannedFor ?: today, time, reminderInterval())

internal fun ChatEditDraft.withReminderBefore(minutes: Int?): ChatEditDraft {
    val start = startInstant()
    return when {
        minutes == null -> copy(remindAt = null)
        start == null -> this
        else -> copy(remindAt = start.minus(Duration.ofMinutes(minutes.toLong())))
    }
}

private fun ChatEditDraft.moveTo(day: LocalDate, newStart: LocalTime?): ChatEditDraft {
    val remind = remindAt
    val oldStart = startInstant()
    val moved = when {
        remind == null -> null
        // 시작 시각을 지우면 그 시각에 매달린 알림도 사라진다. 시작 시각이 원래 없던 벽시계 알림만 남는다.
        newStart == null -> remind.takeIf { oldStart == null }
        oldStart == null -> remind
        else -> remind.plus(Duration.between(oldStart, day.atWallClock(newStart)))
    }
    return copy(plannedFor = day, startTime = newStart, remindAt = moved)
}
