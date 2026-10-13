package com.untangle.feature.notice.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class NoticeResponseDto(
    @SerialName("notices") val notices: List<NoticeDto>? = null,
)

@Serializable
internal data class NoticeDto(
    @SerialName("id") val id: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("body") val body: String? = null,
    @SerialName("imageUrl") val imageUrl: String? = null,
    @SerialName("createdAt") val createdAt: String? = null,
    @SerialName("personal") val personal: Boolean? = null,
)
