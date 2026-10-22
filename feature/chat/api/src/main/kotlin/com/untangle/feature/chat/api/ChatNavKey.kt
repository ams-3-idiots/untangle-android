package com.untangle.feature.chat.api

import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

/** 같은 탭은 클래스로 찾으므로 채팅 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
@Serializable
data class ChatNavKey(override val request: ChatRequest? = null) : RequestKey
