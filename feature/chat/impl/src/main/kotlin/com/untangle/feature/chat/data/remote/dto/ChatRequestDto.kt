package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * `@SerialName`도 naming strategy도 없다 — 프로퍼티 이름이 곧 wire 키라 리네임이 곧 wire 변경.
 */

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
