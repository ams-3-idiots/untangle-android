package com.untangle.feature.chat.data.remote.datasource

import com.untangle.core.network.checkResponse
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

/**
 * Thin remote seam for the AI co-planning endpoints [#120]: calls [ChatSessionService] and unwraps each
 * `Response<Dto>` through core:network's [checkResponse] (2xx+body → body, non-2xx →
 * [com.untangle.core.network.error.HttpResponseException]). It **does not** catch anything — exceptions
 * (`HttpResponseException` / `IOException` / other) propagate as-is; the single translation point is
 * [com.untangle.feature.chat.data.repository.ChatRepositoryImpl]'s `runCatching` (api-dto-code-gen
 * §4.5/§7). The per-request `Idempotency-Key` is passed through from the repository (which owns the
 * fresh-UUID-per-request / reuse-on-retry policy). `@Inject` constructor — no provider needed; only
 * the [ChatSessionService] is provided (ChatServiceModule). Feature-local, `internal`.
 */
internal class ChatRemoteDataSource @Inject constructor(
    private val service: ChatSessionService,
) {
    suspend fun createSession(key: String): CreateSessionResponse =
        checkResponse(service.createSession(key))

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
