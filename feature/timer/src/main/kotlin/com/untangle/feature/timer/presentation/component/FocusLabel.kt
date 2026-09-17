package com.untangle.feature.timer.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.feature.timer.R

private const val SECONDS_PER_MINUTE = 60

private const val MINUTES_PER_HOUR = 60

/**
 * 표시할 분. 나머지 초는 버린다 — 아직 채우지 않은 1분을 채웠다고 말하지 않기 위해서다.
 * `null`은 1분을 채우지 못해 표시할 값이 없다는 뜻이다.
 */
internal fun focusedMinutesOrNull(seconds: Int): Int? =
    (seconds / SECONDS_PER_MINUTE).takeIf { it > 0 }

/** 누적 집중 시간의 표시 문구. `null`이면 그 자리에 아무것도 그리지 않는다. */
@Composable
internal fun focusLabel(seconds: Int): String? {
    val minutes = focusedMinutesOrNull(seconds) ?: return null
    return if (minutes < MINUTES_PER_HOUR) {
        stringResource(R.string.timer_focus_minutes, minutes)
    } else {
        stringResource(R.string.timer_focus_hours, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
    }
}
