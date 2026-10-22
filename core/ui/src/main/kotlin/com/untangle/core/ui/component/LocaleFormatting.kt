package com.untangle.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.time.formatDate
import com.untangle.core.common.time.formatDuration
import com.untangle.core.common.time.supportedAppLocale
import com.untangle.core.ui.R
import java.time.LocalDate
import java.util.Locale

@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales.let { locales ->
    supportedAppLocale(List(locales.size()) { locales[it] })
}

@Composable
fun dateLabel(date: LocalDate, skeleton: String = "MMMd"): String = formatDate(date, skeleton, appLocale())

@Composable
fun durationLabel(minutes: Int): String = formatDuration(minutes, appLocale())

/** 누적 집중 시간. 한 시간이 넘으면 분을 두 자리로 채우는 언어(한국어 "1시간 00분")는 리소스가 정한다. */
@Composable
fun focusDurationLabel(minutes: Int): String =
    if (minutes >= MINUTES_PER_HOUR && booleanResource(R.bool.ui_focus_pads_minutes)) {
        stringResource(R.string.ui_focus_hours_padded_minutes, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
    } else {
        durationLabel(minutes)
    }

private const val MINUTES_PER_HOUR = 60
