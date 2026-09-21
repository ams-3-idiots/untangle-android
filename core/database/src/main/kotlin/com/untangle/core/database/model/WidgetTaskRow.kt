package com.untangle.core.database.model

import androidx.room.ColumnInfo

/**
 * [com.untangle.core.database.dao.TaskDao.observeWidgetTasks] 의 행 — 위젯이 그리는 데 필요한
 * 컬럼만 싣는다.
 *
 * [remainingCount] 는 이 행의 값이 아니라 **그 읽기가 센 전체 개수**라 모든 행에 같은 값으로
 * 실린다. 목록은 읽기 상한에 잘리지만 이 값은 잘리지 않는다. 결과가 비면 개수를 실어 올 자리도
 * 없는데, 목록과 개수가 같은 술어를 쓰므로 그때의 전체 개수는 0 이다.
 */
data class WidgetTaskRow(
    val id: String,
    val title: String,
    @ColumnInfo(name = "remind_at")
    val remindAt: String?,
    @ColumnInfo(name = "remaining_count")
    val remainingCount: Int,
)
