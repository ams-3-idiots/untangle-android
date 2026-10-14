package com.untangle.feature.notice.data.remote.service

import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import retrofit2.Response
import retrofit2.http.GET

internal interface NoticeService {

    @GET("notices")
    suspend fun getNotices(): Response<NoticeResponseDto>
}
