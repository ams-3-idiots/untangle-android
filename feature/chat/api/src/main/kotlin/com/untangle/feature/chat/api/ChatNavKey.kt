package com.untangle.feature.chat.api

import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

@Serializable
data class ChatNavKey(override val request: ChatRequest? = null) : RequestKey

fun Navigator.navigateToChat(request: ChatRequest) = navigate(ChatNavKey(request))
