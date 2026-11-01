package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EngagementDao
import javax.inject.Inject

private const val SOURCE = "todo_sheet"
private const val KIND_EDITING = "editing"

/** 편집 중 신호는 사용자에게 알리지 않는 부수 작업이라 쓰기 실패는 기록만 하고 삼킨다. */
internal class EditingActivityRepository @Inject constructor(
    private val engagementDao: EngagementDao,
    private val crashReporter: CrashReporter,
) {

    suspend fun setEditing(editing: Boolean) {
        runCatchingCancellable {
            if (editing) engagementDao.setActivity(SOURCE, KIND_EDITING) else engagementDao.clearActivity(SOURCE)
        }.onFailure { crashReporter.recordException(it) }
    }
}
