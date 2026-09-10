package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * `@SerialName`도 naming strategy도 없다 — 프로퍼티 이름이 곧 wire 키라 리네임이 곧 wire 변경.
 */

@Serializable
internal data class DecomposeTargetDto(
    val title: String,
    val notes: String? = null,
)

@Serializable
internal data class DecomposeStartRequest(
    val target: DecomposeTargetDto,
    val instruction: String? = null,
)

@Serializable
internal data class DecomposeMessageRequest(
    val message: String,
)

@Serializable
internal data class DumpRequest(
    val text: String,
    val existingTaskTitles: List<String>,
    val clientNow: String,
)

@Serializable
internal data class SingleAddRequest(
    val text: String,
    val clientNow: String? = null,
)

@Serializable
internal data class TodayTaskDto(
    val clientTaskId: String,
    val title: String,
    val done: Boolean,
    val importance: Int? = null,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
)

@Serializable
internal data class SuggestRequest(
    val situation: String,
    val todayTasks: List<TodayTaskDto>,
)

@Serializable
internal data class SubtaskRequestDto(
    val id: String,
    val title: String,
)

@Serializable
internal data class SessionTaskRequestDto(
    val id: String,
    val title: String,
    val description: String = "",
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val subtasks: List<SubtaskRequestDto> = emptyList(),
)

@Serializable
internal data class ChatTurnRequest(
    val message: String,
    val tasks: List<SessionTaskRequestDto>,
)
