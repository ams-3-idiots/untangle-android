package com.untangle.feature.timer.data.repository

import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.logFocusRecordSaved
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.model.TimerMode
import java.util.UUID
import javax.inject.Inject

internal class FocusRecordRepository @Inject constructor(
    private val focusRecordDao: FocusRecordDao,
    private val taskDao: TaskDao,
    private val transactions: TransactionRunner,
    private val analytics: AnalyticsHelper,
) {

    /** 구간 행과 누적 갱신은 한 트랜잭션이다 — 한쪽만 쓰이면 화면이 보는 누적과 이력이 갈린다. */
    suspend fun save(record: FocusRecord) {
        val now = utcNowIsoMillis()
        val entity = record.toEntity(now)
        transactions.run {
            focusRecordDao.insert(entity)
            taskDao.addFocusedSeconds(record.taskId, record.seconds, now)
            // 할 일의 누적은 "그 할 일과 하위 작업 전체에 쓴 시간"이라, 하위 작업에 귀속된 구간도
            // 부모에 함께 더한다 — 그래서 하위 작업들의 누적 합과 부모의 누적은 일치하지 않는다.
            if (record.rootTaskId != record.taskId) {
                taskDao.addFocusedSeconds(record.rootTaskId, record.seconds, now)
            }
        }
        analytics.logFocusRecordSaved(entity, record.isSample)
    }
}

private fun FocusRecord.toEntity(createdAt: String) = FocusRecordEntity(
    id = UUID.randomUUID().toString(),
    taskId = taskId,
    rootTaskId = rootTaskId,
    startedAt = startedAt.toUtcIsoMillis(),
    endedAt = endedAt.toUtcIsoMillis(),
    seconds = seconds,
    mode = mode.toCode(),
    sessionId = sessionId,
    createdAt = createdAt,
)

private fun TimerMode.toCode(): String = when (this) {
    TimerMode.POMODORO -> "pomodoro"
    TimerMode.STOPWATCH -> "stopwatch"
    TimerMode.BREAK -> error("휴식 구간은 저장하지 않는다")
}
