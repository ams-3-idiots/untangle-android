package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.AiSessionTaskEntity

/** 소속 관계 테이블이라 `tasks` 의 soft delete 규율이 적용되지 않는다 — 삭제는 하드 DELETE. */
@Dao
interface AiSessionTaskDao {

    @Upsert
    suspend fun upsertAll(rows: List<AiSessionTaskEntity>)

    @Query("SELECT task_id FROM ai_session_tasks WHERE session_id = :sessionId")
    suspend fun getTaskIds(sessionId: String): List<String>

    @Query("DELETE FROM ai_session_tasks WHERE session_id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM ai_session_tasks WHERE session_id = :sessionId AND task_id IN (:taskIds)")
    suspend fun delete(sessionId: String, taskIds: List<String>)
}
