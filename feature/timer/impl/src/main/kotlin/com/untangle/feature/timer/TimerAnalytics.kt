package com.untangle.feature.timer

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerSession

internal fun AnalyticsHelper.logFocusStarted(session: TimerSession, estimatedMinutes: Int?) {
    val segment = session.segment ?: return
    logEvent("focus_session_started", mapOf(
        "task_id" to segment.rootTaskId,
        "is_sample" to segment.isSample,
        "session_id" to segment.sessionId,
        "mode" to session.mode.analyticsValue(),
        "estimated_minutes" to estimatedMinutes,
        "planned_seconds" to session.plannedMillis?.div(1_000),
    ))
}

internal fun AnalyticsHelper.logFocusEnded(session: TimerSession, reason: String) {
    val segment = session.segment ?: return
    logEvent("focus_session_ended", mapOf(
        "task_id" to segment.rootTaskId,
        "is_sample" to segment.isSample,
        "session_id" to segment.sessionId,
        "mode" to session.mode.analyticsValue(),
        "end_reason" to reason,
    ))
}

internal fun AnalyticsHelper.logFocusRecordSaved(record: FocusRecordEntity, isSample: Boolean) = logEvent(
    "focus_record_saved", mapOf(
        "record_id" to record.id,
        "task_id" to record.taskId,
        "is_sample" to isSample,
        "root_task_id" to record.rootTaskId,
        "session_id" to record.sessionId,
        "started_at" to record.startedAt,
        "ended_at" to record.endedAt,
        "focused_seconds" to record.seconds,
        "mode" to record.mode,
    ),
)

internal fun AnalyticsHelper.logTimerTaskStatusChanged(row: TaskEntity, status: String) = logEvent(
    "task_status_changed", mapOf(
        "task_id" to row.id,
        "is_sample" to row.isSample,
        "parent_id" to row.parentId,
        "from" to row.status,
        "to" to status,
        "size_at_creation" to row.estimatedMinutes,
        "focused_seconds" to row.focusedSeconds,
        "source" to "timer",
    ),
)

private fun TimerMode.analyticsValue(): String = when (this) {
    TimerMode.POMODORO -> "pomodoro"
    TimerMode.STOPWATCH -> "stopwatch"
    TimerMode.BREAK -> "break"
}
