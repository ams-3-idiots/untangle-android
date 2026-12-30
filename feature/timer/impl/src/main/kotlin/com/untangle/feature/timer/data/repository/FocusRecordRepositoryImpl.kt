package com.untangle.feature.timer.data.repository

import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.logFocusRecordSaved
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.feature.timer.data.mapper.toEntity
import com.untangle.feature.timer.domain.model.FocusRecord
import com.untangle.feature.timer.domain.repository.FocusRecordRepository
import javax.inject.Inject

internal class FocusRecordRepositoryImpl @Inject constructor(
    private val focusRecordDao: FocusRecordDao,
    private val taskDao: TaskDao,
    private val transactions: TransactionRunner,
    private val analytics: AnalyticsHelper,
) : FocusRecordRepository {

    override suspend fun save(record: FocusRecord) {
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
