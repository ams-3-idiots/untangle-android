package com.untangle.feature.chat.data.remote.service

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
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * 경로는 앞슬래시 없는 상대 경로 — baseUrl이 이미 `.../api/v1/`로 끝나 앞슬래시는 경로 중복이 된다.
 * `Idempotency-Key` = 논리 요청당 새 UUID, 재시도에는 재사용(서버 dedup).
 */
internal interface ChatSessionService {

    @POST("ai-sessions")
    suspend fun createSession(
        @Header("Idempotency-Key") key: String,
    ): Response<CreateSessionResponse>

    @POST("ai-sessions/{sessionId}/chat")
    suspend fun chat(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: ChatTurnRequest,
    ): Response<ChatTurnResponse>

    @POST("ai-sessions/decompose")
    suspend fun startDecompose(
        @Header("Idempotency-Key") key: String,
        @Body body: DecomposeStartRequest,
    ): Response<DecomposeResponse>

    @POST("ai-sessions/{sessionId}/decompose")
    suspend fun continueDecompose(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DecomposeMessageRequest,
    ): Response<DecomposeResponse>

    @POST("ai-sessions/{sessionId}/dump")
    suspend fun dump(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DumpRequest,
    ): Response<DumpResponse>

    @POST("ai-sessions/{sessionId}/single-add")
    suspend fun singleAdd(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: SingleAddRequest,
    ): Response<SingleAddResponse>

    @POST("ai-sessions/{sessionId}/suggest")
    suspend fun suggest(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: SuggestRequest,
    ): Response<SuggestResponse>
}
