package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.EngagementDao
import java.util.UUID
import javax.inject.Inject

private const val KIND_EDITING = "editing"

/** engagement 신호는 사용자에게 알리지 않는 부수 작업이라 쓰기 실패는 기록만 하고 삼킨다. */
internal class PlanEngagementRepository @Inject constructor(
    private val engagementDao: EngagementDao,
    private val crashReporter: CrashReporter,
) {

    // ViewModel마다 새 인스턴스다 — 늦게 도는 앞 ViewModel의 onCleared가 새 ViewModel의 행을 지우지 않게 한다.
    private val source = "plan_sheet:${UUID.randomUUID()}"

    suspend fun setEditing(editing: Boolean) {
        runCatchingCancellable {
            if (editing) engagementDao.setActivity(source, KIND_EDITING) else engagementDao.clearActivity(source)
        }.onFailure { crashReporter.recordException(it) }
    }

    /** 앱 세션 밖(배경)이면 DAO가 남기지 않는다. */
    suspend fun recordTodayTasksViewed(targetDay: String) {
        runCatchingCancellable {
            engagementDao.recordTodayTasksViewed(targetDay, UUID.randomUUID().toString(), utcNowIsoMillis())
        }.onFailure { crashReporter.recordException(it) }
    }
}
