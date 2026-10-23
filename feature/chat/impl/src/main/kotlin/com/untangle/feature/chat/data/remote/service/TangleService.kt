package com.untangle.feature.chat.data.remote.service

import com.untangle.feature.chat.data.remote.dto.TangleChatRequestDto
import com.untangle.feature.chat.data.remote.dto.TangleChatResponseDto
import com.untangle.feature.chat.data.remote.dto.TangleProgressDto
import com.untangle.feature.chat.data.remote.dto.TangleSyncRequestDto
import com.untangle.feature.chat.data.remote.dto.TangleSyncResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * 백엔드 탱글 중계(`/api/v2/tangle/*`). baseUrl이 `.../api/v1/`로 끝나므로 `../v2/`로 한 단계 올라간다 —
 * 앞슬래시 절대 경로는 baseUrl의 경로 접두를 버린다. 앱은 탱글 서버를 직접 부르지 않는다.
 */
internal interface TangleService {

    @POST("../v2/tangle/chat")
    suspend fun chat(@Body body: TangleChatRequestDto): Response<TangleChatResponseDto>

    @GET("../v2/tangle/chat/progress")
    suspend fun progress(
        @Query("session_id") sessionId: String,
        @Query("turn_id") turnId: String,
    ): Response<TangleProgressDto>

    @POST("../v2/tangle/sync")
    suspend fun sync(@Body body: TangleSyncRequestDto): Response<TangleSyncResponseDto>
}
