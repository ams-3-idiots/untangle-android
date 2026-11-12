package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * 일반 발화(`message`)와 묶음 제출(`questionSetId`·`answers`) 중 한 형태만 채운다 — 섞으면 422.
 * 쓰지 않는 필드는 기본값(`null`·빈 목록)이라 본문에서 빠진다(network Json에 encodeDefaults가 없다).
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class ChatRequestDto(
    // 서버가 필수로 받는 빈 목록이다 — 할 일은 서버가 자기 DB에서 읽는다.
    @EncodeDefault val tasks: List<JsonObject> = emptyList(),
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

/**
 * [decision]은 `accepted`·`rejected`, [applyStatus]는 수락에만(`applied`·`failed`) — 그 경우에 없는 값은 빠진다.
 * 적용한 일정 변경안은 [appliedItemId] 대신 기기 안 일정 번호와 회차 원래 시작 시각을 싣는다(가정 계약).
 */
@Serializable
internal data class ProposalResultRequestDto(
    val proposalId: String,
    val decision: String,
    val applyStatus: String? = null,
    val appliedItemId: String? = null,
    val applyErrorCode: String? = null,
    val appliedEventId: Long? = null,
    val appliedOriginalStart: Long? = null,
)
