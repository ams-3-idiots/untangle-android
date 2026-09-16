package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 집중 타이머가 잰 구간. `tasks.focused_seconds` 와 어긋나면 **이쪽이 정본**이고 그 컬럼이 사본이다.
 * [taskId]·[rootTaskId] 에 FK 는 걸지 않는다 — `tasks` 는 soft delete 체계라 참조 대상이 사라지지
 * 않고, 유일한 하드 삭제인 계정 wipe(`TaskDao.deleteAll`)는 오히려 FK 에 걸린다.
 */
@Entity(
    tableName = "focus_records",
    indices = [
        Index(value = ["task_id"]),
        Index(value = ["root_task_id"]),
        Index(value = ["started_at"]),
    ],
)
data class FocusRecordEntity(
    @PrimaryKey
    val id: String,
    /** 실제로 집중한 행 — 하위작업이면 그 하위작업의 id 다. */
    @ColumnInfo(name = "task_id")
    val taskId: String,
    /** [taskId] 가 속한 최상위 할 일 — 하위작업 시간을 부모 단위로 합산할 때 쓴다. */
    @ColumnInfo(name = "root_task_id")
    val rootTaskId: String,
    /** UTC ISO-8601 밀리초 `YYYY-MM-DDTHH:mm:ss.SSS'Z'` — 사전순=시간순이 정렬의 전제다. */
    @ColumnInfo(name = "started_at")
    val startedAt: String,
    @ColumnInfo(name = "ended_at")
    val endedAt: String,
    /** 일시 정지를 뺀 실제 집중 초 — `ended_at - started_at` 와 같지 않을 수 있다. */
    val seconds: Int,
    val mode: String,
    /** 한 번의 타이머 실행을 묶는 키 — 한 실행이 여러 구간 행으로 쪼개진다. */
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    /** 사용자가 설정한 목표 초; null = 목표 없이 잰 구간. */
    @ColumnInfo(name = "planned_seconds")
    val plannedSeconds: Int? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
)
