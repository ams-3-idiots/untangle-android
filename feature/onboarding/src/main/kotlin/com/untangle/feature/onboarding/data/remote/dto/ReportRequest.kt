package com.untangle.feature.onboarding.data.remote.dto

import kotlinx.serialization.Serializable

/** @param sessionText 신고 대상 줄을 표시한 transcript — 서버 상한 20000자. */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
