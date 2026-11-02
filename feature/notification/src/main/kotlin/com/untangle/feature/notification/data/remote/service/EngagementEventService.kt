package com.untangle.feature.notification.data.remote.service

import com.untangle.feature.notification.data.remote.dto.EngagementBatchRequestDto
import com.untangle.feature.notification.data.remote.dto.EngagementBatchResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

internal interface EngagementEventService {

    @POST("engagement-events/batch")
    suspend fun postBatch(
        @Header("X-Expected-Account") accountId: String,
        @Body body: EngagementBatchRequestDto,
    ): Response<EngagementBatchResponseDto>
}
