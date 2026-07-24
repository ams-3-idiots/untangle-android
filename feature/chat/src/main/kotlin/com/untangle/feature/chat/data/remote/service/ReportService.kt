package com.untangle.feature.chat.data.remote.service

import com.untangle.feature.chat.data.remote.dto.ReportRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Feature-owned Retrofit service — `POST report`, AI 대화 백엔드와 같은 baseUrl(상대 경로·앞슬래시
 * 없음). `Response<Unit>`: 서버는 ack만 한다.
 */
internal interface ReportService {

    @POST("report")
    suspend fun submitReport(@Body body: ReportRequest): Response<Unit>
}
