package com.untangle.feature.chat.data.remote.service

import com.untangle.feature.chat.data.remote.dto.ChatTurnRequest
import com.untangle.feature.chat.data.remote.dto.ChatTurnResponse
import com.untangle.feature.chat.data.remote.dto.CreateSessionResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Headers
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
    @Headers("X-Ai-Chat-Version: 3")
    suspend fun chat(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        /** IANA 이름(`Asia/Seoul`) — 서버가 알림 시각을 이 기준으로 계산한다. 오프셋(`+09:00`)은 422. */
        @Header("X-Time-Zone") timeZone: String,
        /** 이 요청 직전 미전송 할 일을 올린 결과(`TaskFlushResult.wire`). 서버는 기록만 하고 거절하지 않는다. */
        @Header("X-Task-Flush") taskFlush: String,
        @Body body: ChatTurnRequest,
    ): Response<ChatTurnResponse>
}
