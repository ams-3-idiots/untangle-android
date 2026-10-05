package com.untangle.feature.plan

import com.untangle.core.analytics.event.api.AnalyticsHelper

/**
 * mockk 대신 실체를 쓰는 이유: 검증 대상이 "불렀는가"가 아니라 **어떤 이름·키·값으로 나갔는가**다.
 * 파라미터 맵은 호출부가 넘긴 그대로 보관한다(GA4 정규화는 core:analytics 소관).
 */
internal class RecordingAnalyticsHelper : AnalyticsHelper {

    val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type to params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit

    fun ofType(type: String): List<Map<String, Any?>> =
        events.filter { it.first == type }.map { it.second }

    fun single(type: String): Map<String, Any?> = ofType(type).single()
}
