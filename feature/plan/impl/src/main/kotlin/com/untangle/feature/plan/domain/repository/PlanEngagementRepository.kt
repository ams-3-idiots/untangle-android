package com.untangle.feature.plan.domain.repository

internal interface PlanEngagementRepository {

    suspend fun setEditing(editing: Boolean)

    /** 앱 세션 밖(배경)이면 DAO가 남기지 않는다. */
    suspend fun recordTodayTasksViewed(targetDay: String)
}
