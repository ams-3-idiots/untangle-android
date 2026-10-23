package com.untangle.feature.chat.data.remote.dto

import com.untangle.feature.chat.domain.model.TangleBriefing
import com.untangle.feature.chat.domain.model.TangleProposal
import com.untangle.feature.chat.domain.model.TangleQuestion
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * `/api/v2/tangle/*` 본문. 백엔드가 탱글 스키마(snake_case)를 그대로 중계하므로 키는 `@SerialName`으로 맞춘다.
 * 네트워크 Json은 `encodeDefaults = false`다 — 요청에서 기본값이 있는 프로퍼티는 값이 기본값과 같으면 키째 빠진다.
 * 그래서 늘 실려야 하는 칸(null 포함)에는 기본값을 두지 않고, 생략해야 하는 칸([TangleInputDto])에만 둔다.
 */

@Serializable
internal data class TangleChatRequestDto(
    @SerialName("session_id") val sessionId: String,
    @SerialName("turn_id") val turnId: String,
    val input: TangleInputDto,
    val context: TangleContextDto,
)

/** `text`와 `answers` 중 하나만 키로 실린다 — 둘 다 실리면 백엔드가 422로 거절한다. */
@Serializable
internal data class TangleInputDto(
    val text: String? = null,
    val answers: List<TangleAnswerDto>? = null,
)

@Serializable
internal data class TangleAnswerDto(
    @SerialName("question_id") val questionId: String,
    @SerialName("option_id") val optionId: String?,
    val text: String?,
)

@Serializable
internal data class TangleContextDto(
    @SerialName("requested_at") val requestedAt: String,
    @SerialName("time_zone") val timeZone: String,
    @SerialName("selected_targets") val selectedTargets: List<TangleTargetDto>,
)

@Serializable
internal data class TangleTargetDto(
    val category: String,
    val id: String,
)

@Serializable
internal data class TangleTextDto(
    val text: String? = null,
)

@Serializable
internal data class TangleAskDto(
    val type: String? = null,
    val text: String? = null,
    val questions: List<TangleQuestion>? = null,
    val proposals: List<TangleProposal>? = null,
)

@Serializable
internal data class TangleChatResponseDto(
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("turn_id") val turnId: String? = null,
    @SerialName("response_id") val responseId: String? = null,
    val answer: TangleTextDto? = null,
    val ask: TangleAskDto? = null,
    @SerialName("information_cards") val informationCards: List<TangleBriefing>? = null,
)

@Serializable
internal data class TangleProgressDto(
    @SerialName("turn_id") val turnId: String? = null,
    val stage: String? = null,
    val tool: String? = null,
    val label: String? = null,
    val step: Int? = null,
)

@Serializable
internal data class TangleSyncRequestDto(
    val items: List<TangleSyncItemDto>,
    @SerialName("proposal_results") val proposalResults: List<TangleProposalResultDto>,
)

/** 항목 전체 상태(부분 변경이 아니다). 하위 작업은 보낸 목록으로 교체된다. */
@Serializable
internal data class TangleSyncItemDto(
    val id: String,
    val category: String,
    val title: String,
    @SerialName("is_completed") val isCompleted: Boolean,
    @SerialName("estimated_minutes") val estimatedMinutes: Int?,
    val memo: String?,
    val position: Int,
    val date: String?,
    val time: String?,
    @SerialName("reminder_minutes_before") val reminderMinutesBefore: Int?,
    @SerialName("focused_seconds") val focusedSeconds: Int,
    @SerialName("deleted_at") val deletedAt: String?,
    val subtasks: List<TangleSyncSubtaskDto>,
)

@Serializable
internal data class TangleSyncSubtaskDto(
    val id: String,
    val title: String,
    @SerialName("is_completed") val isCompleted: Boolean,
)

/** `rejected`면 나머지 세 칸이 null, `accepted`면 [applyStatus]가 `applied`·`failed`다. 앱 보관 행으로도 쓴다. */
@Serializable
internal data class TangleProposalResultDto(
    @SerialName("proposal_id") val proposalId: String,
    val decision: String,
    @SerialName("apply_status") val applyStatus: String?,
    @SerialName("applied_item_id") val appliedItemId: String?,
    @SerialName("apply_error_code") val applyErrorCode: String?,
)

@Serializable
internal data class TangleSyncResponseDto(
    @SerialName("item_results") val itemResults: List<TangleSyncStatusDto>? = null,
    @SerialName("proposal_results") val proposalResults: List<TangleSyncStatusDto>? = null,
)

@Serializable
internal data class TangleSyncStatusDto(
    val id: String? = null,
    @SerialName("proposal_id") val proposalId: String? = null,
    val status: String? = null,
)

/** 탱글이 만든 오류 본문 — 백엔드가 만든 오류는 [ProblemDto]다. */
@Serializable
internal data class TangleErrorEnvelopeDto(
    val error: TangleErrorDto? = null,
)

@Serializable
internal data class TangleErrorDto(
    val code: String? = null,
    val message: String? = null,
    val retryable: Boolean? = null,
)
