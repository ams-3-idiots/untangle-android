package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * AI 세션이 만든 할 일의 소속 관계. 사용자 데이터가 아니라 관계 행이므로 soft delete 규율의
 * 문서화 예외 — 하드 DELETE 로 지운다. `tasks` 가 하드 삭제되는 유일한 경로는
 * `TaskDao.deleteAll()`(계정 삭제 wipe)이고 그때 CASCADE 로 함께 사라진다.
 */
@Entity(
    tableName = "ai_session_tasks",
    primaryKeys = ["session_id", "task_id"],
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["task_id"])],
)
data class AiSessionTaskEntity(
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "task_id")
    val taskId: String,
)
