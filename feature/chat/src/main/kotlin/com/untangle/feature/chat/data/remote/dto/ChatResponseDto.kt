package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * Response DTOs for the AI co-planning session endpoints [#120] — the exact wire shapes the
 * self-hosted AI proxy returns (baseUrl `.../api/v1/`, service paths relative). Per api-dto-code-gen
 * §3 every field is **nullable with a `= null` default**: the server spec is still moving and a
 * missing/`null` key must never crash decoding (core:network's `Json { ignoreUnknownKeys = true }`
 * already drops *unknown* keys; nullable+default defends *absent/null* ones — a different role).
 * The property names are camelCase and equal the wire keys exactly, so no `@SerialName` is needed
 * (core:network's `Json` has no naming strategy — the property name IS the wire key). All defensive
 * lifting to non-null domain values happens in `ChatDtoMappers.kt` — the raw DTO never crosses out
 * of `data/`. Feature-local, `internal`.
 */

/** `POST ai-sessions` → the created session's id. */
@Serializable
internal data class CreateSessionResponse(
    val sessionId: String? = null,
)

/**
 * One AI-proposed task, the server's `TaskDraft`. The chat flows only surface title/memo/importance/
 * estimate today (date/time/reminder/sourceExcerpt columns are carried by the schema #95 but not shown
 * yet), but all are modeled so the DTO stays faithful to the wire.
 */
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
 * 쪼개기 (Split) response — from both `POST ai-sessions/decompose` (start) and
 * `POST ai-sessions/{sessionId}/decompose` (continue). Two shapes distinguished by [items]:
 * `items == null` → **question turn** (use [options] as reply chips); a non-null [items] array →
 * **decompose turn** (the ordered replacement steps). The ACL preserves this null (see
 * `toDecomposeResult`) — collapsing it to an empty list would erase the question/decompose distinction.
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

/** 생각쏟아내기 (BrainDump) response — `POST ai-sessions/{sessionId}/dump`. */
@Serializable
internal data class DumpResponse(
    val proposalId: String? = null,
    val tasks: List<TaskDraftDto>? = null,
    val assistantText: String? = null,
)

/** 빠른추가 (QuickAdd) response — `POST ai-sessions/{sessionId}/single-add`. [task] null = no card. */
@Serializable
internal data class SingleAddResponse(
    val proposalId: String? = null,
    val task: TaskDraftDto? = null,
    val assistantText: String? = null,
)

/**
 * The one "now" pick nested in a [SuggestResponse]. Note [firstStep] here is a **plain string**
 * (a one-line physical action), unlike [DecomposeResponse.firstStep] which is a full `TaskDraft`
 * object — the wire types differ, so decoding it as an object throws and fails the whole response.
 */
@Serializable
internal data class NowTaskDto(
    val clientTaskId: String? = null,
    val title: String? = null,
    val firstStep: String? = null,
    val reason: String? = null,
)

/**
 * 지금뭐하지 (WhatNow) response — `POST ai-sessions/{sessionId}/suggest`. `reorderedTaskIds` is carried
 * on the wire but out of scope for this issue (nowTask display + 담기 only), so the domain result drops it.
 */
@Serializable
internal data class SuggestResponse(
    val proposalId: String? = null,
    val reorderedTaskIds: List<String>? = null,
    val nowTask: NowTaskDto? = null,
    val assistantText: String? = null,
)
