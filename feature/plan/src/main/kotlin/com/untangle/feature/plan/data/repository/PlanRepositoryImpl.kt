package com.untangle.feature.plan.data.repository

import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.data.mapper.toPlanTaskDetail
import com.untangle.feature.plan.data.mapper.toPlanTasks
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.repository.PlanRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"
private const val IMPORTANCE_LOW = 3

internal class PlanRepositoryImpl internal constructor(
    private val taskDao: TaskDao,
    private val clock: Clock,
) : PlanRepository {

    @Inject
    constructor(taskDao: TaskDao) : this(taskDao, Clock.systemDefaultZone())

    override fun today(): LocalDate = logicalToday(clock)

    override fun observeDay(day: LocalDate): Flow<List<PlanTask>> =
        taskDao.observePlanDay(day.toString()).map { it.toPlanTasks() }

    override suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean {
        val now = nowStamp()
        return taskDao.transitionStatusOfPlannedParent(
            id = taskId,
            day = plannedFor.toString(),
            from = if (isDone) STATUS_ACTIVE else STATUS_DONE,
            to = if (isDone) STATUS_DONE else STATUS_ACTIVE,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        ) != null
    }

    override suspend fun getTaskDetail(id: String): PlanTaskDetail? {
        val row = taskDao.getTask(id) ?: return null
        return row.toPlanTaskDetail(taskDao.observeSubtasks(id).first())
    }

    override suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?) {
        val now = nowStamp()
        taskDao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun updateSubtaskTitle(id: String, title: String) {
        val now = nowStamp()
        taskDao.updateTitle(id = id, title = title, editedAt = now, updatedAt = now)
    }

    override suspend fun setSubtaskDone(id: String, isDone: Boolean) {
        val now = nowStamp()
        taskDao.setStatus(
            id = id,
            status = if (isDone) STATUS_DONE else STATUS_ACTIVE,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        )
        if (isDone) taskDao.completeParentIfSubtasksDone(subtaskId = id, completedAt = now, updatedAt = now)
    }

    override suspend fun addSubtask(parentId: String, title: String): String? {
        val parent = taskDao.getTask(parentId) ?: return null
        val id = UUID.randomUUID().toString()
        val now = nowStamp()
        taskDao.upsert(
            TaskEntity(
                id = id,
                title = title,
                importance = IMPORTANCE_LOW,
                status = STATUS_ACTIVE,
                parentId = parentId,
                // 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다 — 샘플 아래 행은 부모를 따른다.
                isSample = parent.isSample,
                // 하위 행도 부모의 배정일을 따라야 그 날 타임라인과 완료 연쇄가 같은 날짜 축에 선다.
                plannedFor = parent.plannedFor,
                sortOrder = taskDao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun setRemindAt(id: String, remindAt: Instant?): Boolean {
        if (remindAt != null && remindAt.isBefore(clock.instant())) return false
        taskDao.setRemindAt(id, remindAt?.toUtcIsoMillis(), nowStamp())
        return true
    }

    override suspend fun delete(id: String) {
        val now = nowStamp()
        taskDao.softDeleteWithSubtasks(id, deletedAt = now, updatedAt = now)
    }

    private fun nowStamp(): String = Instant.now(clock).toUtcIsoMillis()
}
