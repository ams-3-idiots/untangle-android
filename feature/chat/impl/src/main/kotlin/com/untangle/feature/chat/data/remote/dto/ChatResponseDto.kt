package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * 전 필드 nullable + `= null` 기본값 — `ignoreUnknownKeys`는 *unknown* 키만 막고, absent/null 키를
 * 막는 건 nullable+기본값 쪽이다(역할이 다르다).
 */

@Serializable
internal data class CreateSessionResponse(
    val sessionId: String? = null,
)

@Serializable
internal data class SubtaskDto(
    val id: String? = null,
    val title: String? = null,
    val changeType: String? = null,
    val isCompleted: Boolean? = null,
)

@Serializable
internal data class TaskDto(
    val id: String? = null,
    val title: String? = null,
    val description: String? = null,
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val plannedFor: String? = null,
    val plannedTime: String? = null,
    val changeType: String? = null,
    val subtasks: List<SubtaskDto>? = null,
    val scheduleCleared: Boolean? = null,
    val isCompleted: Boolean? = null,
)

/** [type]이 턴 종류를 가른다 — 다른 필드의 유무로 추론하지 않는다. */
@Serializable
internal data class ChatResponseDto(
    val type: String? = null,
    val message: String? = null,
    val options: List<String>? = null,
    val questionSetId: String? = null,
    val questions: List<QuestionDto>? = null,
    val proposals: List<ProposalDto>? = null,
    val briefing: BriefingDto? = null,
)

/**
 * 제안 카드 하나(v4). [changeType]이 `created`면 [before], `deleted`면 [after]가 null이다.
 * 일정 변경안(`update_event`·`delete_event`, 서버 계약은 가정)은 [eventId]·[originalStart]로 서버 사본의 회차를, [seen]으로
 * AI가 본 값을, [changes]로 고치기의 새 값(바꾸는 항목만)을 싣는다.
 */
@Serializable
internal data class ProposalDto(
    val proposalId: String? = null,
    val proposalType: String? = null,
    val changeType: String? = null,
    val before: TaskDto? = null,
    val after: TaskDto? = null,
    val eventId: Long? = null,
    val originalStart: Long? = null,
    val seen: EventValuesDto? = null,
    val changes: EventValuesDto? = null,
)

/** 시각은 epoch 밀리초다. */
@Serializable
internal data class EventValuesDto(
    val start: Long? = null,
    val end: Long? = null,
    val title: String? = null,
    val location: String? = null,
    val description: String? = null,
)

@Serializable
internal data class BriefingDto(
    val date: String? = null,
    val plans: List<TaskDto>? = null,
    val todos: List<TaskDto>? = null,
    val planCount: Int? = null,
    val todoCount: Int? = null,
)

/** 질문 묶음의 질문 하나(v3). [questionSetId][ChatResponseDto.questionSetId]와 함께만 온다. */
@Serializable
internal data class QuestionDto(
    val id: Int? = null,
    val text: String? = null,
    val options: List<QuestionOptionDto>? = null,
)

@Serializable
internal data class QuestionOptionDto(
    val id: Int? = null,
    val text: String? = null,
)
