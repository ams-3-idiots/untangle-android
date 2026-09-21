package com.untangle.feature.widget.presentation

import android.content.Context
import com.untangle.core.common.time.toWallClockTime
import com.untangle.feature.widget.R
import java.time.Instant

private const val NOON = 12

/**
 * 사용자가 정한 알림 시각을 오전·오후를 앞에 붙인 12시간 표기로 적는다. 기기의 24시간 설정을
 * 따르지 않는 것은 앱 안의 알림 칩이 같은 표기를 쓰기 때문이다 — 같은 할 일의 시각이 두 자리에서
 * 다르게 읽히면 안 된다.
 */
internal fun Context.widgetTimeLabel(at: Instant): String {
    val time = at.toWallClockTime()
    val meridiem = getString(if (time.hour < NOON) R.string.widget_time_am else R.string.widget_time_pm)
    val hour = time.hour % NOON
    return getString(R.string.widget_time_format, meridiem, if (hour == 0) NOON else hour, time.minute)
}

