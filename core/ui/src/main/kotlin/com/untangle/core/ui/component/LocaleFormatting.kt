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

/**
 * 누적 집중 초의 표시 문구. 나머지 초는 버린다 — 아직 채우지 않은 1분을 채웠다고 말하지 않기 위해서다.
 * `null`은 1분을 채우지 못해 표시할 값이 없다는 뜻이라, 호출자는 그 자리에 아무것도 그리지 않는다.
 */
@Composable
fun focusLabel(seconds: Int): String? {
    val minutes = (seconds / SECONDS_PER_MINUTE).takeIf { it > 0 } ?: return null
    return focusDurationLabel(minutes)
}

private const val MINUTES_PER_HOUR = 60
private const val SECONDS_PER_MINUTE = 60
