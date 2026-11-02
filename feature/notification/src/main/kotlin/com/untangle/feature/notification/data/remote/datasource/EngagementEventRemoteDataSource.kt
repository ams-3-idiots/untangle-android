package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.notification.data.remote.dto.EngagementBatchRequestDto
import com.untangle.feature.notification.data.remote.dto.EngagementBatchResponseDto
import com.untangle.feature.notification.data.remote.service.EngagementEventService
import javax.inject.Inject

private const val HTTP_TOO_MANY_REQUESTS = 429

/** 429는 `Retry-After`(초)를 실어야 해서 [checkResponse] 대신 [TooManyRequestsException]으로 던진다. */
internal class EngagementEventRemoteDataSource @Inject constructor(
    private val engagementEventService: EngagementEventService,
) {

    suspend fun postBatch(accountId: String, body: EngagementBatchRequestDto): EngagementBatchResponseDto {
        val response = engagementEventService.postBatch(accountId, body)
        if (response.code() == HTTP_TOO_MANY_REQUESTS) {
            throw TooManyRequestsException(response.headers()["Retry-After"]?.trim()?.toLongOrNull())
        }
        return checkResponse(response)
    }
}

// ponytail: Retry-After의 HTTP-date 형식은 읽지 않고 null(일반 백오프)로 둔다.
internal class TooManyRequestsException(val retryAfterSeconds: Long?) : Exception("429 Retry-After=$retryAfterSeconds")
