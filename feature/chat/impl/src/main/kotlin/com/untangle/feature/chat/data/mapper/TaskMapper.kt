package com.untangle.feature.chat.data.mapper

import com.untangle.feature.chat.domain.model.TaskStatus

internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}
