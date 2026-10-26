package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * 전 필드 nullable + `= null` 기본값 — `ignoreUnknownKeys`는 *unknown* 키만 막고, absent/null 키를
 * 막는 건 nullable+기본값 쪽이다(역할이 다르다). 프로퍼티 이름이 곧 wire 키.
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

/**
 * [type]이 턴 종류를 가른다 — 다른 필드의 유무로 추론하지 않는다.
 * [tasks]는 변경 후 **전체 스냅샷**(배열 순서 = 실행 순서)이라 `null`(목록 없음)과 빈 배열(전부 삭제)이 다르다.
 */
@Serializable
internal data class ChatTurnResponse(
    val type: String? = null,
    val outcome: String? = null,
    val message: String? = null,
    val options: List<String>? = null,
    val tasks: List<TaskDto>? = null,
    val questionSetId: String? = null,
    val questions: List<QuestionDto>? = null,
    val proposals: List<ProposalDto>? = null,
    val briefing: BriefingDto? = null,
)

/** 제안 카드 하나(v4). [changeType]이 `created`면 [before], `deleted`면 [after]가 null이다. */
@Serializable
internal data class ProposalDto(
    val proposalId: String? = null,
    val proposalType: String? = null,
    val changeType: String? = null,
    val before: TaskDto? = null,
    val after: TaskDto? = null,
)

@Serializable
internal data class BriefingDto(
    val date: String? = null,
    val plans: List<TaskDto>? = null,
    val todos: List<TaskDto>? = null,
    val planCount: Int? = null,
    val todoCount: Int? = null,
)

/** 질문 묶음의 질문 하나(v3). [questionSetId][ChatTurnResponse.questionSetId]와 함께만 온다. */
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

/**
 * 오류 본문(RFC7807, 401/404/409/422/429/503). 429는 [title]만이 할당량 소진과 일시 혼잡을 가르고,
 * 409는 [code]가 이미 답한 질문 묶음(`question_set_not_pending`)을 가른다.
 */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val code: String? = null,
)
