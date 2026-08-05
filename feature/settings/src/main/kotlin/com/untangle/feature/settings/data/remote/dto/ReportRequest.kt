package com.untangle.feature.settings.data.remote.dto

import kotlinx.serialization.Serializable

/** 프로퍼티명이 곧 wire 키다(`@SerialName` 없음). feature:chat 신고 경로와 공유하는 서버 계약. */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
