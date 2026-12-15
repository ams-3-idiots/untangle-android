package com.untangle.feature.timer.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EngagementDao
import com.untangle.feature.timer.domain.repository.FocusActivityRepository
import javax.inject.Inject

private const val SOURCE = "timer_session"
private const val KIND_FOCUSING = "focusing"

/** 집중 중 신호는 사용자에게 알리지 않는 부수 작업이라 쓰기 실패는 기록만 하고 삼킨다. */
internal class FocusActivityRepositoryImpl @Inject constructor(
    private val engagementDao: EngagementDao,
    private val crashReporter: CrashReporter,
) : FocusActivityRepository {

    override suspend fun setFocusing(focusing: Boolean) {
        runCatchingCancellable {
            if (focusing) engagementDao.setActivity(SOURCE, KIND_FOCUSING) else engagementDao.clearActivity(SOURCE)
        }.onFailure { crashReporter.recordException(it) }
    }
}
