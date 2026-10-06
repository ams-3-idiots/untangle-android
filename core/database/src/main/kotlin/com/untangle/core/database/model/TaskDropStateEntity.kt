package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 계획 탭에서 끌어 놓은 시각 — 겹친 블록의 칸 순서를 정하는 기기 전용 값. `tasks`의 컬럼 계약은 iOS 와
 * 1:1 인 공동 DDL 이고 서버로 보내지 않는 값이라 거기 칸을 더하지 않는다.
 *
 * FK 가 `CASCADE` 인 것은 이 행의 수명을 할 일 행에 묶기 위해서다. 계정 wipe(`TaskDao.deleteAll`)가
 * `tasks`를 비우면 이 행도 함께 사라진다.
 */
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
