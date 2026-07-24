package com.untangle.feature.chat.data.remote.service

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
 * Feature-owned Retrofit service(공유 `Retrofit`로 생성). Paths **relative, no leading slash** —
 * baseUrl이 이미 `.../api/v1/`로 끝나 앞슬래시는 경로 중복이 된다. Auth `@Headers` 없음
 * (core:network 인터셉터 소관). `Idempotency-Key` = 논리 요청당 새 UUID, 재시도에 재사용(서버 dedup).
 */
internal interface ChatSessionService {

    @POST("ai-sessions")
    suspend fun createSession(
        @Header("Idempotency-Key") key: String,
    ): Response<CreateSessionResponse>

    /** This call *creates* the decompose session (no path id yet). */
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
