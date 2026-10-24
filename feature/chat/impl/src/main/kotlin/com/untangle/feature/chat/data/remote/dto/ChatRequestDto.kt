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

/**
 * 일반 발화(`message`)와 묶음 제출(`questionSetId`·`answers`) 중 한 형태만 채운다 — 섞으면 422.
 * 쓰지 않는 필드는 기본값(`null`·빈 목록)이라 본문에서 빠진다(network Json에 encodeDefaults가 없다).
 */
@Serializable
internal data class ChatTurnRequest(
    val tasks: List<TaskRequestDto>,
    val message: String? = null,
    val questionSetId: String? = null,
    val answers: List<AnswerRequestDto>? = null,
    val proposalResults: List<ProposalResultRequestDto> = emptyList(),
)

/** [type]은 `choice`(→[optionId])·`text`(→[text])·`skip` — 그 형태가 쓰지 않는 값은 빠진다. */
@Serializable
internal data class AnswerRequestDto(
    val questionId: Int,
    val type: String,
    val optionId: Int? = null,
    val text: String? = null,
)

/** [decision]은 `accepted`·`rejected`, [applyStatus]는 수락에만(`applied`·`failed`) — 그 경우에 없는 값은 빠진다. */
@Serializable
internal data class ProposalResultRequestDto(
    val proposalId: String,
    val decision: String,
    val applyStatus: String? = null,
    val appliedItemId: String? = null,
    val applyErrorCode: String? = null,
)
