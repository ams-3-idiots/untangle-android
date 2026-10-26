package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.service.ChatSessionService
import java.time.ZoneId
import javax.inject.Inject

internal class ChatRemoteDataSource @Inject constructor(
    private val service: ChatSessionService,
) {
    suspend fun createSession(key: String): CreateSessionResponse =
        checkResponse(service.createSession(key))

    suspend fun chat(sessionId: String, body: ChatTurnRequest, key: String, taskFlush: String): ChatTurnResponse =
        checkResponse(service.chat(sessionId, key, ZoneId.systemDefault().id, taskFlush, body))
}
