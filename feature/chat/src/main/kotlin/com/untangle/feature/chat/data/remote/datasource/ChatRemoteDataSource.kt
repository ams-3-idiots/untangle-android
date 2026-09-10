package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import com.untangle.feature.chat.data.remote.dto.DecomposeMessageRequest
import com.untangle.feature.chat.data.remote.dto.DecomposeResponse
import com.untangle.feature.chat.data.remote.dto.DecomposeStartRequest
import com.untangle.feature.chat.data.remote.dto.DumpRequest
import com.untangle.feature.chat.data.remote.dto.DumpResponse
import com.untangle.feature.chat.data.remote.dto.SingleAddRequest
import com.untangle.feature.chat.data.remote.dto.SingleAddResponse
import com.untangle.feature.chat.data.remote.dto.SuggestRequest
import com.untangle.feature.chat.data.remote.dto.SuggestResponse
import com.untangle.feature.chat.data.remote.service.ChatSessionService
import javax.inject.Inject

internal class ChatRemoteDataSource @Inject constructor(
    private val service: ChatSessionService,
) {
    suspend fun createSession(key: String): CreateSessionResponse =
        checkResponse(service.createSession(key))

    suspend fun chat(sessionId: String, body: ChatTurnRequest, key: String): ChatTurnResponse =
        checkResponse(service.chat(sessionId, key, body))

    suspend fun startDecompose(body: DecomposeStartRequest, key: String): DecomposeResponse =
        checkResponse(service.startDecompose(key, body))

    suspend fun continueDecompose(sessionId: String, body: DecomposeMessageRequest, key: String): DecomposeResponse =
        checkResponse(service.continueDecompose(sessionId, key, body))

    suspend fun dump(sessionId: String, body: DumpRequest, key: String): DumpResponse =
        checkResponse(service.dump(sessionId, key, body))

    suspend fun singleAdd(sessionId: String, body: SingleAddRequest, key: String): SingleAddResponse =
        checkResponse(service.singleAdd(sessionId, key, body))

    suspend fun suggest(sessionId: String, body: SuggestRequest, key: String): SuggestResponse =
        checkResponse(service.suggest(sessionId, key, body))
}
