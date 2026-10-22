package com.untangle.core.ui.component

import android.content.Context
import com.untangle.core.ui.R
import java.time.LocalTime

/** 끝이 시작과 같은 오전·오후면 끝의 오전·오후를 생략한다("오전 10:00 ~ 11:30"). */
fun Context.clockRangeLabel(start: LocalTime, end: LocalTime): String {
    val endText = if (isAfternoon(end) == isAfternoon(start)) {
        getString(R.string.ui_time_range_end_same_meridiem, clockHour12(end), end.minute)
    } else {
        clockLabel(end)
    }
    return getString(R.string.ui_time_range, clockLabel(start), endText)
}
