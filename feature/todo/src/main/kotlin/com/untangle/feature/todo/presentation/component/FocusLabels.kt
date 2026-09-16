package com.untangle.feature.todo.presentation.component

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.time.focusedTimeOrNull
import com.untangle.feature.todo.R

/** 카드·하위 작업 행 배지의 문구. `null`이면 그 자리에 배지를 그리지 않는다. */
@Composable
internal fun focusBadgeLabel(seconds: Int): String? =
    focusLabel(seconds, R.string.todo_focus_badge_minutes, R.string.todo_focus_badge_hours)

/** 수정 시트 '실제 집중 시간' 행의 값 — 라벨이 이미 '집중'을 말하므로 접미가 없다. */
@Composable
internal fun focusValueLabel(seconds: Int): String? =
    focusLabel(seconds, R.string.todo_focus_value_minutes, R.string.todo_focus_value_hours)

@Composable
private fun focusLabel(seconds: Int, @StringRes minutesRes: Int, @StringRes hoursRes: Int): String? {
    val focused = focusedTimeOrNull(seconds) ?: return null
    return if (focused.hours == 0) {
        stringResource(minutesRes, focused.minutes)
    } else {
        stringResource(hoursRes, focused.hours, focused.minutes)
    }
}
