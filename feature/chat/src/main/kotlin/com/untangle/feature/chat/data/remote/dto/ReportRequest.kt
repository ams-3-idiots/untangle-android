package com.untangle.feature.chat.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * Request body for `POST report`. Request DTO(우리가 저작) — 필수 [reportType]·[content]는 non-null
 * (서버가 빈 `content`를 거절), 문맥 필드는 nullable. Property name == wire key(no `@SerialName`).
 *
 * @param sessionId 서버 AI 세션 id, or null.
 * @param sessionText the transcript with the reported line flagged (≤20000), or null.
 */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
