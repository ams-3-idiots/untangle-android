package com.untangle.feature.notification.data.remote.dto

import kotlinx.serialization.Serializable

/** `application/problem+json` 오류 본문. 여기서 읽는 것은 `code` 하나다. */
@Serializable
internal data class NotificationProblemDto(
    val code: String? = null,
)
