package com.untangle.feature.plan.data.repository

import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.feature.plan.data.mapper.toPlanTasks
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.repository.PlanRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"

internal class PlanRepositoryImpl internal constructor(
    private val taskDao: TaskDao,
    private val clock: Clock,
) : PlanRepository {

    @Inject
    constructor(taskDao: TaskDao) : this(taskDao, Clock.systemDefaultZone())

    override fun today(): LocalDate = logicalToday(clock)

    override fun observeDay(day: LocalDate): Flow<List<PlanTask>> =
        taskDao.observePlanDay(day.toString()).map { it.toPlanTasks() }

    override fun observeDaysWithTasks(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>> =
        taskDao.observeDaysWithParents(from.toString(), to.toString()).map { days ->
            days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
        }

    override suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean {
        val now = Instant.now(clock).toUtcIsoMillis()
        return taskDao.transitionStatusOfPlannedParent(
            id = taskId,
            day = plannedFor.toString(),
            from = if (isDone) STATUS_ACTIVE else STATUS_DONE,
            to = if (isDone) STATUS_DONE else STATUS_ACTIVE,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        ) != null
    }
}
