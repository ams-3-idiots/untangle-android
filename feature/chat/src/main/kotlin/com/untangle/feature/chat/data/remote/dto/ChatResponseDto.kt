package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * Response DTOs. Every field **nullable with a `= null` default** — missing/`null` 키가 디코딩을
 * 깨면 안 된다(`ignoreUnknownKeys`는 *unknown* 키만 방어, nullable+default가 *absent/null* 키를
 * 방어 — 다른 역할). Property name == wire key(프로퍼티 리네임이 곧 wire 변경). Non-null lifting은
 * 전부 `ChatDtoMappers.kt` — raw DTO는 `data/` 밖으로 나가지 않는다.
 */

@Serializable
internal data class CreateSessionResponse(
    val sessionId: String? = null,
)

/** The server's `TaskDraft` — 8필드 전부 도메인 [com.untangle.feature.chat.domain.model.Task]로 lift된다. */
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
 * Two shapes by [items]: `null` = question turn([options] = reply chips), non-null = decompose turn.
 * The ACL preserves this null — 빈 리스트로 접으면 question/decompose 구분이 사라진다.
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

/** [task] null = no card. */
@Serializable
internal data class SingleAddResponse(
    val proposalId: String? = null,
    val task: TaskDraftDto? = null,
    val assistantText: String? = null,
)

/**
 * [firstStep] is a **plain string**, unlike [DecomposeResponse.firstStep](full `TaskDraft` object) —
 * 객체로 디코딩하면 throw로 응답 전체가 실패한다.
 */
@Serializable
internal data class NowTaskDto(
    val clientTaskId: String? = null,
    val title: String? = null,
    val firstStep: String? = null,
    val reason: String? = null,
)

/** [reorderedTaskIds] is carried on the wire but unused — the domain result drops it. */
@Serializable
internal data class SuggestResponse(
    val proposalId: String? = null,
    val reorderedTaskIds: List<String>? = null,
    val nowTask: NowTaskDto? = null,
    val assistantText: String? = null,
)
