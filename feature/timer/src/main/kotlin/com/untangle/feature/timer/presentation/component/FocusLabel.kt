package com.untangle.feature.timer.presentation.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.time.focusedTimeOrNull
import com.untangle.feature.timer.R

/** 누적 집중 시간의 표시 문구. `null`이면 그 자리에 아무것도 그리지 않는다. */
@Composable
internal fun focusLabel(seconds: Int): String? {
    val focused = focusedTimeOrNull(seconds) ?: return null
    return if (focused.hours == 0) {
        stringResource(R.string.timer_focus_minutes, focused.minutes)
    } else {
        stringResource(R.string.timer_focus_hours, focused.hours, focused.minutes)
    }
}
