package com.untangle.feature.timer.domain.repository

import com.untangle.feature.timer.domain.model.Task
import kotlinx.coroutines.flow.Flow

internal interface TaskRepository {

    /** 할 일이 없거나 삭제됐으면 null. */
    suspend fun getTask(taskId: String): Task?

    fun observeTask(taskId: String): Flow<Task?>

    /**
     * 하위 작업 체크와 부모 완료는 같은 `tasks` 행 쓰기라 하나로 받는다. 마지막 하위를 끝내면 부모도
     * 완료되고 그 이벤트도 찍는다.
     */
    suspend fun setStatus(taskId: String, isDone: Boolean)
}
