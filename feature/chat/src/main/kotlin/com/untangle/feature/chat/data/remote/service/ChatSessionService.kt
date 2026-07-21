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
 * The chat feature's own Retrofit service for the AI co-planning session endpoints [#120], created
 * from the shared [retrofit2.Retrofit] core:network injects (see `ChatServiceModule`). Every method
 * returns `Response<Dto>` (unwrapped by [ChatRemoteDataSource][com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource]
 * via `checkResponse`; the single exception→domain translation is in `ChatRepositoryImpl`).
 *
 * Paths are **relative, no leading slash** (baseUrl already ends `.../api/v1/`). No `@Headers` for
 * auth — `Accept`/`Authorization: Bearer` are core:network interceptor concerns (api-dto-code-gen §4).
 * Every AI call carries an **`Idempotency-Key`** header: a fresh UUID per logical request, reused
 * verbatim across retries so a retried call is deduplicated server-side. Feature-local, `internal`.
 */
internal interface ChatSessionService {

    /** Create a bare AI session (the id the dump/single-add/suggest flows then target). */
    @POST("ai-sessions")
    suspend fun createSession(
        @Header("Idempotency-Key") key: String,
    ): Response<CreateSessionResponse>

    /** Start a Split (decompose) session — this call *creates* the session (no path id yet). */
    @POST("ai-sessions/decompose")
    suspend fun startDecompose(
        @Header("Idempotency-Key") key: String,
        @Body body: DecomposeStartRequest,
    ): Response<DecomposeResponse>

    /** Continue a Split session with the user's follow-up message. */
    @POST("ai-sessions/{sessionId}/decompose")
    suspend fun continueDecompose(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DecomposeMessageRequest,
    ): Response<DecomposeResponse>

    /** BrainDump — structure free text into tasks within a session. */
    @POST("ai-sessions/{sessionId}/dump")
    suspend fun dump(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DumpRequest,
    ): Response<DumpResponse>

    /** QuickAdd — distil a one-line text into a single task draft within a session. */
    @POST("ai-sessions/{sessionId}/single-add")
    suspend fun singleAdd(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: SingleAddRequest,
    ): Response<SingleAddResponse>

    /** WhatNow — recommend one "now" pick given the user's situation and today's tasks. */
    @POST("ai-sessions/{sessionId}/suggest")
    suspend fun suggest(
        @Path("sessionId") sessionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: SuggestRequest,
    ): Response<SuggestResponse>
}
