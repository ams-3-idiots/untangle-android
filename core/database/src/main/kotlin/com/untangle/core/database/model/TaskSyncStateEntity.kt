package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * 서버 동기화가 [TaskEntity] 행마다 들고 있어야 하는 값. `tasks`의 컬럼 계약은 iOS 와 1:1 인 공동
 * DDL 이라 여기 넣지 않는다 — [measurementStatus] 외의 값은 모바일 내부 구현이라 두 플랫폼이 같은
 * 이름을 쓸 근거가 없다.
 *
 * FK 가 `CASCADE` 인 것은 이 행의 수명을 할 일 행에 묶기 위해서다. 계정 wipe(`TaskDao.deleteAll`)가
 * `tasks`를 비우면 상태 행도 함께 사라진다 — 지워진 계정의 [lastServerRevision]이 남으면 다음
 * 계정의 `If-Match`가 어긋난다.
 */
@Entity(
    tableName = "task_sync_state",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TaskSyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "task_id")
    val taskId: String,
    /**
     * `OBSERVABLE` | `INSUFFICIENT_DATA`. 상태 행을 처음 만들 때 한 번 정하고 그 뒤에 바꾸지 않는다
     * — 서버 계약이 최초 저장 뒤의 수정을 막았다. 값의 정본은 [MeasurementStatus].
     */
    @ColumnInfo(name = "measurement_status")
    val measurementStatus: String,
    /**
     * 서버가 마지막으로 준 revision; null = 서버에 아직 없는 행. 서버 응답으로만 바꾼다 — 기기가
     * 스스로 올리면 `If-Match`가 무엇을 덮는지 모르는 채 덮게 된다.
     */
    @ColumnInfo(name = "last_server_revision")
    val lastServerRevision: Long? = null,
    /**
     * 서버가 받아들인 `tasks.updated_at` 그대로; null = 한 번도 전송되지 않은 행. 응답을 받은 시각이나
     * 현재 시각으로 쓰면 요청이 오가는 동안 들어온 편집이 전송 완료로 덮인다.
     */
    @ColumnInfo(name = "synced_updated_at")
    val syncedUpdatedAt: String? = null,
)

/** [TaskSyncStateEntity.measurementStatus]의 유효값. Room 이 CHECK 를 표현하지 못해 상수로 둔다. */
object MeasurementStatus {
    /** 만들어진 시점부터 계측이 보장되는 행. */
    const val OBSERVABLE = "OBSERVABLE"

    /** 계측을 보장할 근거가 없는 과거 집단. 완료 여부와 무관하다. */
    const val INSUFFICIENT_DATA = "INSUFFICIENT_DATA"
}
