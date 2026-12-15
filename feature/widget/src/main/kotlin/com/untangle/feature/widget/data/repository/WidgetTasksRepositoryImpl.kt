package com.untangle.feature.widget.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.retryOnError
import com.untangle.feature.widget.data.mapper.toInboxTasks
import com.untangle.feature.widget.data.mapper.toWidgetTasks
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.domain.repository.WidgetTasksRepository
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class WidgetTasksRepositoryImpl @Inject constructor(
    private val taskDao: TaskDao,
    private val crashReporter: CrashReporter,
) : WidgetTasksRepository {
    override fun observeDayPlan(day: LocalDate): Flow<List<WidgetTask>> =
        taskDao.observeActiveParents(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toWidgetTasks() }

    override fun observeInbox(): Flow<List<WidgetTask>> =
        taskDao.observeActiveUndatedParents()
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toInboxTasks() }

    // retryOnError 를 붙이면 읽기가 실패할 때 첫 프레임이 영영 그려지지 않는다.
    override suspend fun loadDayPlan(day: LocalDate): List<WidgetTask> =
        taskDao.observeActiveParents(day.toString()).first().toWidgetTasks()

    override suspend fun loadInbox(): List<WidgetTask> = taskDao.observeActiveUndatedParents().first().toInboxTasks()

    override suspend fun markDayPlanTaskDone(id: String, day: LocalDate): Boolean {
        val now = utcNowIsoMillis()
        return taskDao.transitionStatusOfPlannedParent(
            id = id,
            day = day.toString(),
            from = STATUS_ACTIVE,
            to = STATUS_DONE,
            completedAt = now,
            updatedAt = now,
            newEventId = { UUID.randomUUID().toString() },
        ) != null
    }

    override suspend fun markInboxTaskDone(id: String): Boolean {
        val now = utcNowIsoMillis()
        return taskDao.completeUndatedParent(id, completedAt = now, updatedAt = now) { UUID.randomUUID().toString() } != null
    }
}
