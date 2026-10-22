package com.untangle.core.ui.component

import android.content.Context
import com.untangle.core.common.time.appLocale
import com.untangle.core.ui.R
import java.time.LocalTime

fun Context.clockRangeLabel(start: LocalTime, end: LocalTime): String {
    val endText = if (appLocale().language == "ko" && isAfternoon(end) == isAfternoon(start)) {
        getString(R.string.ui_time_range_end_same_meridiem, clockHour12(end), end.minute)
    } else {
        clockLabel(end)
    }
    return getString(R.string.ui_time_range, clockLabel(start), endText)
}
