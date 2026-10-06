package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded

/** [TaskEntity]와 끌어 놓은 시각을 한 쿼리로 읽는 행 — 따로 관찰해 합치면 한 트랜잭션의 놓기가 중간 상태를 방출한다. */
data class PlanDayRow(
    @Embedded val task: TaskEntity,
    @ColumnInfo(name = "dropped_at") val droppedAt: String?,
)
