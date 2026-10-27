package com.untangle.core.ui.component

import android.content.Context
import com.untangle.core.ui.R
import java.time.LocalTime

/** 끝의 오전·오후 생략은 언어 리소스가 정한다(한국어만 "오전 10:00 ~ 11:30"). */
fun Context.clockRangeLabel(start: LocalTime, end: LocalTime): String {
    val omitsMeridiem = resources.getBoolean(R.bool.ui_time_range_omits_shared_meridiem)
    val endText = if (omitsMeridiem && isAfternoon(end) == isAfternoon(start)) {
        getString(R.string.ui_time_range_end_same_meridiem, clockHour12(end), end.minute)
    } else {
        clockLabel(end)
    }
    return getString(R.string.ui_time_range, clockLabel(start), endText)
}
