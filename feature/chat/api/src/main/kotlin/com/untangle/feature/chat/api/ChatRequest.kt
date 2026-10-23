package com.untangle.feature.chat.api

import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

/** [itemId](쪼갤 할 일)와 [splitIntro](대상 없는 쪼개기 인사)는 함께 쓰지 않는다. */
@Serializable
data class ChatRequest(
    override val id: String,
    val source: String,
    val itemId: String? = null,
    val splitIntro: Boolean = false,
) : NavRequest
