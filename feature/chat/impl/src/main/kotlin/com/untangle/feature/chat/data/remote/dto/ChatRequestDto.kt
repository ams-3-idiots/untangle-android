package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class SubtaskRequestDto(
    val id: String,
    val title: String,
)

@Serializable
internal data class TaskRequestDto(
    val id: String,
    val title: String,
    val description: String = "",
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val plannedFor: String? = null,
    val plannedTime: String? = null,
    val subtasks: List<SubtaskRequestDto> = emptyList(),
)

@Serializable
internal data class ChatTurnRequest(
    val message: String,
    val tasks: List<TaskRequestDto>,
)
