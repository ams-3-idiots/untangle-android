package com.untangle.core.analytics.event.impl

import android.os.Bundle

/**
 * 빈 맵은 `null` — 파라미터 없는 이벤트와 기본 파라미터 **해제**가 둘 다 null로 표현되므로 빈
 * Bundle을 만들지 않는다([EnvironmentTags.defaultParams]).
 */
internal fun Map<String, AnalyticsValue>.toBundle(): Bundle? {
    if (isEmpty()) return null
    return Bundle(size).apply {
        forEach { (name, value) ->
            when (value) {
                is AnalyticsValue.Text -> putString(name, value.value)
                is AnalyticsValue.Num -> putLong(name, value.value)
                is AnalyticsValue.Real -> putDouble(name, value.value)
            }
        }
    }
}
