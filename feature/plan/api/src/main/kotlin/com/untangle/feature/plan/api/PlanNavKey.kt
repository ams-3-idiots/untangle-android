package com.untangle.feature.plan.api

import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.request.RequestKey
import com.untangle.core.navigation.request.newRequestId
import kotlinx.serialization.Serializable

/** 같은 탭은 클래스로 찾으므로 계획 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
@Serializable
data class PlanNavKey(override val request: PlanRequest? = null) : RequestKey

fun Navigator.navigateToPlanDay(date: String) = navigate(PlanNavKey(PlanRequest.ShowDay(date, newRequestId())))
