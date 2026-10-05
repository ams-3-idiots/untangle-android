package com.untangle.feature.plan.domain.model

/** @param isReminderRejected 알림 시각이 지난 시각이라 저장되지 않았으면 `true`. */
internal data class AddedPlanTask(val id: String, val isReminderRejected: Boolean)
