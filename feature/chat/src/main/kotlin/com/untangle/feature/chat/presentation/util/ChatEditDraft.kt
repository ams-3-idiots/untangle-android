package com.untangle.feature.chat.presentation.util

import com.untangle.core.common.time.toPlannedTimeKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.ui.component.ScheduleDraft
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import com.untangle.feature.chat.presentation.contract.state.SubtaskUiState
import com.untangle.feature.chat.presentation.contract.state.TaskUiState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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
 * 알림은 파싱한 원본과 같으면 [origin]의 원문을 그대로 둔다 — 서버가 준 모양(밀리초 없음 등)을
 * 다시 쓰면 손대지 않은 칸이 바뀐 것으로 읽힌다. 파싱할 수 없던 원문은 null로 정리된다.
 */
internal fun ChatEditDraft.applyTo(origin: TaskUiState): TaskUiState {
    val base = origin.toEditDraft(emptyList())
    val date = plannedFor?.format(DateTimeFormatter.ISO_LOCAL_DATE)
    return origin.copy(
        title = title,
        description = memo,
        estimatedMinutes = minutes,
        plannedFor = date,
        plannedTime = startTime?.toPlannedTimeKey().takeIf { date != null },
        remindAt = remindAt?.let { if (it == base.remindAt) origin.remindAt else it.toUtcIsoMillis() },
    )
}

internal val ChatEditDraft.schedule: ScheduleDraft
    get() = ScheduleDraft(day = plannedFor, startTime = startTime, remindAt = remindAt)

internal fun ChatEditDraft.updateSchedule(change: (ScheduleDraft) -> ScheduleDraft): ChatEditDraft =
    change(schedule).let { copy(plannedFor = it.day, startTime = it.startTime, remindAt = it.remindAt) }

// [defaultDay]는 날짜 없는 카드가 일정 줄에 보이는 날이다.
internal fun ChatEditDraft.withStartTime(time: LocalTime?, defaultDay: LocalDate): ChatEditDraft =
    updateSchedule { it.withSchedule(plannedFor ?: defaultDay, time, it.reminderInterval()) }

// 날짜 없는 카드의 "기본 날·시각 없음"은 처음 모습과 같다 — 날짜를 박은 채 저장하면 기존 부모의 시작 시각이 지워진다.
internal fun ChatEditDraft.unpinDefaultDay(origin: ChatEditDraft, defaultDay: LocalDate): ChatEditDraft =
    if (origin.plannedFor == null && plannedFor == defaultDay && startTime == null) copy(plannedFor = null) else this
