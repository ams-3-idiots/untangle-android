package com.untangle.feature.notice.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.retryOnError
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notice.data.local.NoticeLocalStore
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.remote.dto.toNotices
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.model.NoticeFailure
import com.untangle.feature.notice.domain.model.NoticeFailureReason
import com.untangle.feature.notice.domain.repository.NoticeRepository
import java.io.IOException
import java.util.concurrent.CancellationException
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal class NoticeRepositoryImpl @Inject constructor(
    private val noticeRemoteDataSource: NoticeRemoteDataSource,
    private val noticeLocalStore: NoticeLocalStore,
    private val crashReporter: CrashReporter,
) : NoticeRepository {

    override fun observeNotices(): Flow<List<Notice>> =
        noticeLocalStore.observeNotices().retryOnError(crashReporter::recordException)

    override fun observeNotice(id: String): Flow<Notice?> =
        noticeLocalStore.observeNotice(id).retryOnError(crashReporter::recordException)

    override fun observeHasFetchedNotices(): Flow<Boolean> =
        noticeLocalStore.observeHasFetchedNotices().retryOnError(crashReporter::recordException)

    override suspend fun fetchNotices(): Result<List<Notice>> =
        runCatching {
            noticeRemoteDataSource.getNotices().toNotices().also {
                noticeLocalStore.replaceIfAuthenticated(it)
            }
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { exception ->
                val failure = when (exception) {
                    is CancellationException -> throw exception
                    is NoticeFailure -> exception
                    is HttpResponseException -> NoticeFailure(NoticeFailureReason.REMOTE, exception)
                    is IOException -> NoticeFailure(NoticeFailureReason.OFFLINE, exception)
                    else -> NoticeFailure(NoticeFailureReason.UNKNOWN, exception)
                }
                Result.failure(failure)
            },
        )

    override suspend fun markRead(id: String) = withContext(NonCancellable) {
        noticeLocalStore.markRead(id)
    }
}
