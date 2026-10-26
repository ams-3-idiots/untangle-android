package com.untangle.feature.notice.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.retryOnError
import com.untangle.feature.notice.data.local.NoticeLocalStore
import com.untangle.feature.notice.data.remote.datasource.NoticeRemoteDataSource
import com.untangle.feature.notice.data.remote.dto.toNotices
import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.repository.NoticeRepository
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

    override suspend fun fetchNotices(): List<Notice> =
        noticeRemoteDataSource.getNotices().toNotices().also {
            noticeLocalStore.replaceIfAuthenticated(it)
        }

    override suspend fun markRead(id: String) = withContext(NonCancellable) {
        noticeLocalStore.markRead(id)
    }
}
