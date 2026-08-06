package com.untangle.feature.chat.domain.model

internal data class SavedTodo(
    val id: String,
    val title: String,
    val estimatedMinutes: Int?,
    val subtaskCount: Int = 0,
)
