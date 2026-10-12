package com.untangle.feature.timer.data.repository

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.logTimerTaskStatusChanged
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject

internal class TaskRepository @Inject constructor(
    private val taskDao: TaskDao,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
) {

    /** 할 일이 없거나 삭제됐으면 null. */
    suspend fun getTask(taskId: String): Task? =
        taskDao.getTask(taskId)?.toTask(taskDao.observeSubtasks(taskId).first())

    /**
     * 부모 행에는 관찰 쿼리가 없어 하위 작업 스트림에 얹어 다시 읽는다 — Room 무효화는 테이블 단위라
     * 제목만 바뀐 경우에도 이 스트림이 다시 방출한다.
     */
    fun observeTask(taskId: String): Flow<Task?> =
        taskDao.observeSubtasks(taskId)
            .map { subtasks -> taskDao.getTask(taskId)?.toTask(subtasks) }
            // map 안의 getTask도 DB 쿼리라 retryOnError는 map 뒤에 둔다.
            .retryOnError(crashReporter::recordException)

    /**
     * 하위 작업 체크와 부모 완료는 같은 `tasks` 행 쓰기라 하나로 받는다. 마지막 하위를 끝내면 부모도
     * 완료되고 그 이벤트도 찍는다 — 부모 스냅샷은 쓰기 전에 뜬다.
     */
    suspend fun setStatus(taskId: String, isDone: Boolean) {
        val row = taskDao.getTask(taskId) ?: return
        val status = if (isDone) "done" else "active"
        if (row.status == status) return
        val now = utcNowIsoMillis()
        val parentBefore = if (isDone) row.parentId?.let { taskDao.getTask(it) } else null
        taskDao.setStatus(
            id = taskId,
            status = status,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        )
        analytics.logTimerTaskStatusChanged(row, status)
        if (parentBefore != null && taskDao.completeParentIfSubtasksDone(taskId, completedAt = now, updatedAt = now) > 0) {
            analytics.logTimerTaskStatusChanged(parentBefore, "done")
        }
    }
}

private fun TaskEntity.toTask(subtasks: List<TaskEntity>) = Task(
    id = id,
    title = title,
    estimatedMinutes = estimatedMinutes,
    isSample = isSample,
    subtasks = subtasks.map {
        Subtask(
            id = it.id,
            title = it.title,
            isDone = it.status == "done",
            focusedSeconds = it.focusedSeconds,
            completedAt = it.completedAt?.toInstantOrNull(),
        )
    },
)

private fun String.toInstantOrNull(): Instant? = runCatchingCancellable { Instant.parse(this) }.getOrNull()
