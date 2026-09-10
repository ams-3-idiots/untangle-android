package com.untangle.feature.todo.data.remote.dto

import kotlinx.serialization.Serializable

/** 프로퍼티명이 곧 wire 키다(`@SerialName` 없음). `sessionId`/`sessionText`는 chat 경로 전용 필드다. */
@Serializable
internal data class ReportRequest(
    val sessionId: String?,
    val sessionText: String?,
    val reportType: String,
    val content: String,
)
