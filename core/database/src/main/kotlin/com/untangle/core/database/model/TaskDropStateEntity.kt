package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** 계획 탭에서 끌어 놓은 시각 — 겹친 블록의 칸 순서를 정하는 기기 전용 값. `tasks`는 iOS 와 1:1 인 공동 DDL 이라 칸을 더하지 않는다. */
@Entity(
    tableName = "task_drop_state",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TaskDropStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "task_id")
    val taskId: String,
    /** UTC ISO 밀리초 문자열이라 `created_at`과 문자열 비교가 곧 시간순이다. */
    @ColumnInfo(name = "dropped_at")
    val droppedAt: String,
)
