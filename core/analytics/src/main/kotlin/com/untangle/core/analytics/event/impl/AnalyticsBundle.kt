package com.untangle.core.analytics.event.impl

import android.os.Bundle

/**
 * 정규화된 payload를 Firebase가 받는 Bundle로. 빈 맵은 `null` — 파라미터 없는 이벤트와 기본
 * 파라미터 해제가 모두 null로 표현되므로 빈 Bundle을 만들지 않는다.
 *
 * [AnalyticsParams]가 아니라 별도 파일에 두는 이유: 그 파일은 `android.*`를 쓰지 않아야 wire 규칙이
 * 순수 테스트 대상으로 남는다.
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
