package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 진행 중인 세션 한 벌 — 행이 최대 하나라 [id]는 항상 [SINGLETON_ID]다.
 * 시각은 전부 UTC ISO-8601 밀리초(`tasks`와 같은 형식). 단조 축 값은 재부팅을 넘기지 못하므로
 * 디스크에는 벽시계 축으로만 남긴다.
 */
@Entity(tableName = "timer_session")
data class TimerSessionEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "task_id")
    val taskId: String,
    /** 'pomodoro' | 'break'. */
    val mode: String,
    @ColumnInfo(name = "ends_at")
    val endsAt: String,
    /** 정지 시점; null = 진행 중. 재개할 때 이만큼 [endsAt]을 뒤로 민다. */
    @ColumnInfo(name = "paused_at")
    val pausedAt: String? = null,
    @ColumnInfo(name = "started_at")
    val startedAt: String,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
