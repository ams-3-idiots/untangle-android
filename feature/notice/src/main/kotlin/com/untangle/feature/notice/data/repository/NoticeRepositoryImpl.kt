package com.untangle.feature.notice.data.repository

import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.remote.dto.toFetchResult
import com.untangle.feature.notice.domain.model.NoticeFetchFailureReason
import com.untangle.feature.notice.domain.model.NoticeFetchResult
import com.untangle.feature.notice.domain.repository.NoticeRepository
import java.io.IOException
import java.util.concurrent.CancellationException
import javax.inject.Inject

internal class NoticeRepositoryImpl @Inject constructor(
    private val noticeRemoteDataSource: NoticeRemoteDataSource,
) : NoticeRepository {

    override suspend fun fetchNotices(): NoticeFetchResult =
        runCatching {
            noticeRemoteDataSource.getNotices().toFetchResult()
        }.fold(
            onSuccess = { it },
            onFailure = { exception ->
                val reason = when (exception) {
                    is CancellationException -> throw exception
                    is HttpResponseException -> NoticeFetchFailureReason.REMOTE
                    is IOException -> NoticeFetchFailureReason.OFFLINE
                    else -> NoticeFetchFailureReason.UNKNOWN
                }
                NoticeFetchResult.Failure(reason)
            },
        )
}
