package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TaskSyncStateEntity

@Dao
interface TaskSyncStateDao {

    @Query("SELECT * FROM task_sync_state WHERE task_id = :taskId")
    suspend fun get(taskId: String): TaskSyncStateEntity?

    /** ID 대조가 서버 revision 과 맞대어 볼 값. 행 수가 `tasks` 를 넘지 않아 통째로 읽는다. */
    @Query("SELECT * FROM task_sync_state")
    suspend fun getAll(): List<TaskSyncStateEntity>

    @Upsert
    suspend fun upsert(state: TaskSyncStateEntity)

    /**
     * 계정이 바뀐 실행이 처음부터 올리도록 비운다. 할 일 행은 지우지 않는다 — 지우는 것은 세션 폐기의
     * 등록된 삭제(`TaskDataCleaner`)이고, 여기서 지우면 아직 올리지 못한 행을 동기화가 없앤다.
     */
    @Query("DELETE FROM task_sync_state")
    suspend fun deleteAll()
}
