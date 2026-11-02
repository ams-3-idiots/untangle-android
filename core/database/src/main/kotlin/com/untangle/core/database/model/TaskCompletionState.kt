package com.untangle.core.database.model

import androidx.room.ColumnInfo

internal data class TaskCompletionState(
    val status: String,
    @ColumnInfo(name = "planned_for") val plannedFor: String?,
    @ColumnInfo(name = "is_sample") val isSample: Boolean,
)
