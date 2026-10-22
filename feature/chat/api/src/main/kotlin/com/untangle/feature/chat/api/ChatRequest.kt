package com.untangle.feature.chat.api

import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.Serializable

/**
 * [itemId]는 쪼갤 대상 할 일, [splitIntro]는 대상 없이 설명용 할 일의 쪼개기 인사로 들어가는지다(둘을 함께 쓰지 않는다).
 * [source]는 계측 값일 뿐 채팅 동작을 정하지 않는다.
 */
@Serializable
data class ChatRequest(
    override val id: String,
    val source: String,
    val itemId: String? = null,
    val splitIntro: Boolean = false,
) : NavRequest
