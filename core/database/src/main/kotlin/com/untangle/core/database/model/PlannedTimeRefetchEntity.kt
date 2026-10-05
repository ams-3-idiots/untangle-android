package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 행이 있으면 그 할 일의 [TaskEntity.plannedTime]을 서버에서 다시 받아야 한다. `tasks` 행을 새로 만들어 쓰는
 * 경로가 넘겨받지 못하면 표식이 풀리므로 컬럼이 아닌 기기 전용 테이블이고, FK `CASCADE`로 수명은 할 일 행에 묶인다.
 */
@Entity(
    tableName = "task_planned_time_refetch",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class PlannedTimeRefetchEntity(
    @PrimaryKey
    @ColumnInfo(name = "task_id")
    val taskId: String,
)

/** 표식 해제 쓰기가 함께 받는, 표식이 풀린 경로. */
enum class PlannedTimeRefetchRelease {
    BATCH_READ,
    PATCH_RESPONSE,
    CREATED,
    PLANNED_DATE_TIME_WRITE,
}
