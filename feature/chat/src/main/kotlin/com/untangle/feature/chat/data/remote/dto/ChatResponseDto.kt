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
internal data class TaskDraftDto(
    val title: String? = null,
    val memo: String? = null,
    val importance: Int? = null,
    val estimatedMinutes: Int? = null,
    val dueDate: String? = null,
    val dueTime: String? = null,
    val reminderMinutesBefore: Int? = null,
    val sourceExcerpt: String? = null,
)

/**
 * [items] `null` = question turn, non-null = decompose turn. ACL이 이 null을 보존한다 —
 * 빈 리스트로 접으면 두 turn의 구분이 사라진다.
 */
@Serializable
internal data class DecomposeResponse(
    val sessionId: String? = null,
    val proposalId: String? = null,
    val items: List<TaskDraftDto>? = null,
    val options: List<String>? = null,
    val firstStep: TaskDraftDto? = null,
    val assistantText: String? = null,
)

@Serializable
internal data class DumpResponse(
    val proposalId: String? = null,
    val tasks: List<TaskDraftDto>? = null,
    val assistantText: String? = null,
)

@Serializable
internal data class SingleAddResponse(
    val proposalId: String? = null,
    val task: TaskDraftDto? = null,
    val assistantText: String? = null,
)

/**
 * [firstStep]은 [DecomposeResponse.firstStep](`TaskDraft` 객체)과 달리 **문자열** —
 * 객체로 디코딩하면 throw로 응답 전체가 실패한다.
 */
@Serializable
internal data class NowTaskDto(
    val clientTaskId: String? = null,
    val title: String? = null,
    val firstStep: String? = null,
    val reason: String? = null,
)

@Serializable
internal data class SuggestResponse(
    val proposalId: String? = null,
    val reorderedTaskIds: List<String>? = null,
    val nowTask: NowTaskDto? = null,
    val assistantText: String? = null,
)

@Serializable
internal data class SubtaskDto(
    val id: String? = null,
    val title: String? = null,
    val changeType: String? = null,
)

@Serializable
internal data class SessionTaskDto(
    val id: String? = null,
    val title: String? = null,
    val description: String? = null,
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val changeType: String? = null,
    val subtasks: List<SubtaskDto>? = null,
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
    val tasks: List<SessionTaskDto>? = null,
)

/** 오류 본문(RFC7807, 401/404/422/429/503). 429는 [title]만이 할당량 소진과 일시 혼잡을 가른다. */
@Serializable
internal data class ProblemDto(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
)
