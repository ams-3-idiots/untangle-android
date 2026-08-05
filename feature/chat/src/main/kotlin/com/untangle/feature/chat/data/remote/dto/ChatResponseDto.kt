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
