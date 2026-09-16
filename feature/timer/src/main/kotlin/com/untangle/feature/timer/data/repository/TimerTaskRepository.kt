package com.untangle.feature.timer.data.repository

import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.timer.domain.model.TimerSubtask
import com.untangle.feature.timer.domain.model.TimerTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class TimerTaskRepository @Inject constructor(
    private val taskDao: TaskDao,
) {

    /** 할 일이 없거나 삭제됐으면 null. */
    suspend fun getTask(taskId: String): TimerTask? =
        taskDao.getTask(taskId)?.toTimerTask(taskDao.observeSubtasks(taskId).first())

    /**
     * 부모 행에는 관찰 쿼리가 없어 하위 작업 스트림에 얹어 다시 읽는다 — Room 무효화는 테이블 단위라
     * 제목만 바뀐 경우에도 이 스트림이 다시 방출한다.
     */
    fun observeTask(taskId: String): Flow<TimerTask?> =
        taskDao.observeSubtasks(taskId).map { subtasks ->
            taskDao.getTask(taskId)?.toTimerTask(subtasks)
        }

    /** 하위 작업 체크와 부모 완료는 같은 `tasks` 행 쓰기라 하나로 받는다. */
    suspend fun setStatus(taskId: String, isDone: Boolean) {
        taskDao.setStatus(
            id = taskId,
            status = if (isDone) "done" else "active",
            updatedAt = utcNowIsoMillis(),
        )
    }
}

private fun TaskEntity.toTimerTask(subtasks: List<TaskEntity>) = TimerTask(
    id = id,
    title = title,
    subtasks = subtasks.map {
        TimerSubtask(id = it.id, title = it.title, isDone = it.status == "done")
    },
)
