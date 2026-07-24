package com.untangle.feature.settings.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * `POST report` body(property name = wire name — 우리가 작성하는 요청 DTO라 `@SerialName` 불요).
 * feature:chat 신고 경로와 공유 계약. [sessionId]/[sessionText]=chat 전용(설정은 항상 null);
 * [content]=필수 non-blank(≤2000자).
 */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
