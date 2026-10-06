package com.untangle.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded

/**
 * `TaskDao.observePlanDay`의 한 행 — 할 일과 그 할 일을 끌어 놓은 시각([TaskDropStateEntity])을 한
 * 쿼리로 함께 싣는다. 둘을 따로 관찰해 합치면 놓기 한 번(한 트랜잭션)이 중간 상태를 방출한다.
 */
data class PlanDayRow(
    @Embedded val task: TaskEntity,
    /** null = 끌어 놓은 적이 없다(`task_drop_state` 행이 없다). */
    @ColumnInfo(name = "dropped_at") val droppedAt: String?,
)
