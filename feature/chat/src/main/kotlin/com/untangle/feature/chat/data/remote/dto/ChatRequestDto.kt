package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * Request (`@Body`) DTOs for the AI co-planning endpoints [#120]. Unlike the response DTOs
 * (`ChatResponseDto.kt`), **we author these**, so per api-dto-code-gen §3 the *required* fields are
 * non-null — only genuinely optional wire fields are nullable with a `= null` default. The property
 * names are camelCase and equal the wire keys, so no `@SerialName` is needed (core:network's `Json`
 * has no naming strategy — the property name IS the wire key). Feature-local, `internal`.
 */

/** The task to decompose in a Split start request (`POST ai-sessions/decompose`). */
@Serializable
internal data class DecomposeTargetDto(
    val title: String,
    val notes: String? = null,
)

/** `POST ai-sessions/decompose` body — starts a decompose session for [target]. */
@Serializable
internal data class DecomposeStartRequest(
    val target: DecomposeTargetDto,
    val instruction: String? = null,
)

/** `POST ai-sessions/{sessionId}/decompose` body — the user's follow-up [message] (picked option / typed answer). */
@Serializable
internal data class DecomposeMessageRequest(
    val message: String,
)

/** `POST ai-sessions/{sessionId}/dump` body — free [text] plus the existing active titles (de-dup) and the client clock. */
@Serializable
internal data class DumpRequest(
    val text: String,
    val existingTaskTitles: List<String>,
    val clientNow: String,
)

/** `POST ai-sessions/{sessionId}/single-add` body — one-line [text] (clientNow optional). */
@Serializable
internal data class SingleAddRequest(
    val text: String,
    val clientNow: String? = null,
)

/** One of the user's current tasks, sent in a WhatNow [SuggestRequest] so the AI can pick among them. */
@Serializable
internal data class TodayTaskDto(
    val clientTaskId: String,
    val title: String,
    val done: Boolean,
    val importance: Int? = null,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
)

/** `POST ai-sessions/{sessionId}/suggest` body — the user's [situation] plus today's tasks. */
@Serializable
internal data class SuggestRequest(
    val situation: String,
    val todayTasks: List<TodayTaskDto>,
)
