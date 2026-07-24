package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/*
 * Request (`@Body`) DTOs — **we author these**: required fields non-null, 진짜 옵션인 wire 필드만
 * nullable `= null`. Property name == wire key(`Json`에 naming strategy 없음 — 프로퍼티 리네임이
 * 곧 wire 변경, no `@SerialName`).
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
