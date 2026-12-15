package com.untangle.feature.timer.data.repository

import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.logTimerTaskStatusChanged
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.retryOnError
import com.untangle.feature.timer.data.mapper.toTask
import com.untangle.feature.timer.domain.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import com.untangle.feature.timer.domain.repository.TaskRepository
import javax.inject.Inject

internal class TaskRepositoryImpl @Inject constructor(
    private val taskDao: TaskDao,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
) : TaskRepository {

    override suspend fun getTask(taskId: String): Task? =
        taskDao.getTask(taskId)?.toTask(taskDao.observeSubtasks(taskId).first())

    /**
     * 부모 행에는 관찰 쿼리가 없어 하위 작업 스트림에 얹어 다시 읽는다 — Room 무효화는 테이블 단위라
     * 제목만 바뀐 경우에도 이 스트림이 다시 방출한다.
     */
    override fun observeTask(taskId: String): Flow<Task?> =
        taskDao.observeSubtasks(taskId)
            .map { subtasks -> taskDao.getTask(taskId)?.toTask(subtasks) }
            // map 안의 getTask도 DB 쿼리라 retryOnError는 map 뒤에 둔다.
            .retryOnError(crashReporter::recordException)

    // 부모 이벤트는 쓰기 전 스냅샷으로 찍는다.
    override suspend fun setStatus(taskId: String, isDone: Boolean) {
        val row = taskDao.getTask(taskId) ?: return
        val status = if (isDone) "done" else "active"
        if (row.status == status) return
        val now = utcNowIsoMillis()
        val parentBefore = if (isDone) row.parentId?.let { taskDao.getTask(it) } else null
        val cascaded = taskDao.updateStatusAndCompleteParent(
            id = taskId,
            status = status,
            completedAt = if (isDone) now else null,
            updatedAt = now,
            newEventId = { UUID.randomUUID().toString() },
        )
        analytics.logTimerTaskStatusChanged(row, status)
        if (parentBefore != null && cascaded) {
            analytics.logTimerTaskStatusChanged(parentBefore, "done")
        }
    }
}
