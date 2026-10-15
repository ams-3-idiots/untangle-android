package com.untangle.feature.plan.api

import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable

/** 같은 탭은 클래스로 찾으므로 계획 탭 entry는 contentKey를 클래스 이름으로 고정한다. */
@Serializable
data class PlanNavKey(override val request: PlanRequest? = null) : RequestKey
