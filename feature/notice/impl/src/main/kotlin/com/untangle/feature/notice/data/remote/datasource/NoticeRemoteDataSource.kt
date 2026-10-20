package com.untangle.feature.notice.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import com.untangle.feature.notice.data.remote.service.NoticeService
import javax.inject.Inject

internal class NoticeRemoteDataSource @Inject constructor(
    private val noticeService: NoticeService,
) {
    suspend fun getNotices(): NoticeResponseDto = checkResponse(noticeService.getNotices())
}
