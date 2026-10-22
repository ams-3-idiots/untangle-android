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
    // 기본값을 두지 않는다 — network Json에 encodeDefaults가 없어 기본값 필드는 본문에서 빠진다.
    val capabilities: List<String>,
)

/** 이 앱이 질문 묶음(`questions`)을 그릴 수 있다는 표시(#766). 없으면 서버는 질문 하나를 `options`로 보낸다. */
internal const val CAPABILITY_QUESTION_BUNDLE = "question_bundle"
