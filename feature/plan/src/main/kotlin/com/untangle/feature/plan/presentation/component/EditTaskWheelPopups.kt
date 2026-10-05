package com.untangle.feature.plan.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.designsystem.component.UntangleWheelItemHeight
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.plan.R
import java.time.LocalTime

private val ESTIMATE_COLUMN_WIDTH = 108.dp
private val REMINDER_COLUMN_WIDTH = 80.dp
private val WHEEL_POPUP_HEIGHT = 224.dp
private val WHEEL_POPUP_PADDING = 20.dp

private const val MAX_HOURS = 12
private val ESTIMATE_HOUR_OPTIONS: List<Int> = (0..MAX_HOURS).toList()
private const val MINUTE_STEP = 5

/** 5분 단위 — 시간 열이 따로 있으니 60분 이상은 여기 없다. */
private val ESTIMATE_MINUTE_OPTIONS: List<Int> = (0 until 60 step MINUTE_STEP).toList()

private val REMINDER_HOUR_OPTIONS: List<Int> = (1..12).toList()
private val REMINDER_MINUTE_OPTIONS: List<Int> = (0..59).toList()

/**
 * 소요시간 Pill 앵커 팝업 — 시간·분 두 열의 휠. 둘 다 0이면 미설정(`null`)이다. 정본 736:12362.
 *
 * 휠을 고정 크기로 감싸는 것이 `DropdownMenu`를 쓰기 위한 조건이다 — 메뉴 내부 `Column`이
 * 강제하는 `.width(IntrinsicSize.Max)`와 `.verticalScroll(...)`이 그대로 내려가면 `LazyColumn`이
 * intrinsic 측정을 지원하지 않아 크래시하고, 무제한 높이 측정이 휠의 `BoxWithConstraints`를 220dp
 * 기본값으로 폴백시킨다. 고정 크기가 그 두 질의를 끊는다.
 */
@Composable
internal fun EstimateWheelPopup(
    minutes: Int?,
    onSelect: (Int?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val total = minutes ?: 0
    val selectedHour = (total / 60).coerceIn(0, MAX_HOURS)
    // 눈금 밖의 값(AI가 채운 분)이 와도 휠이 첫 항목으로 튀지 않도록 가장 가까운 칸에 붙인다.
    val selectedMinute = ESTIMATE_MINUTE_OPTIONS.minBy { kotlin.math.abs(it - total % 60) }

    fun emit(hour: Int, minute: Int) {
        val sum = hour * 60 + minute
        onSelect(sum.takeIf { it > 0 })
    }

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 두 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .padding(horizontal = WHEEL_POPUP_PADDING / 2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = WHEEL_POPUP_PADDING)) {
                WheelColumn(
                    width = ESTIMATE_COLUMN_WIDTH,
                    items = ESTIMATE_HOUR_OPTIONS,
                    selected = selectedHour,
                    onSelect = { emit(it, selectedMinute) },
                    label = { stringResource(R.string.plan_wheel_hours, it) },
                )
                WheelColumn(
                    width = ESTIMATE_COLUMN_WIDTH,
                    items = ESTIMATE_MINUTE_OPTIONS,
                    selected = selectedMinute,
                    onSelect = { emit(selectedHour, it) },
                    label = { stringResource(R.string.plan_wheel_minutes, it) },
                )
            }
        }
    }
}

/**
 * 알림 시각 앵커 팝업 — 오전/오후·시·분 세 열의 휠. 정본 732:530.
 *
 * `EstimateWheelPopup`과 같은 이유로 `DropdownMenu` 안에서 고정 크기로 감싼다 — 무제한
 * 높이 측정이 휠의 `BoxWithConstraints`를 폴백시키고, `LazyColumn`은 intrinsic 측정을
 * 지원하지 않는다. 알림을 끄는 결정은 이 팝업 밖(호출부 토글) 소관이라 값 없음 상태는
 * 여기서 표현하지 않는다.
 */
@Composable
internal fun ReminderWheelPopup(
    time: LocalTime,
    onSelect: (LocalTime) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val isPm = isAfternoon(time)
    val selectedHour = clockHour12(time)
    val selectedMinute = time.minute

    fun emit(pm: Boolean, hour: Int, minute: Int) {
        val hour24 = when {
            pm && hour != 12 -> hour + 12
            !pm && hour == 12 -> 0
            else -> hour
        }
        onSelect(LocalTime.of(hour24, minute))
    }

    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
        // 포커스를 가져가면 IME가 내려간다 — 제목 입력 도중 칩을 눌러도 키보드가 유지돼야 한다.
        properties = PopupProperties(focusable = false),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 띠는 세 열에 걸쳐 하나다 — 열마다 그리면 가운데가 갈라져 보인다.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .wrapContentHeight()
                    .padding(horizontal = WHEEL_POPUP_PADDING / 2)
                    .height(UntangleWheelItemHeight)
                    .clip(UntangleTheme.shapes.pill)
                    .background(UntangleTheme.colors.background.gray),
            )
            Row(modifier = Modifier.padding(horizontal = WHEEL_POPUP_PADDING)) {
                WheelColumn(
                    width = REMINDER_COLUMN_WIDTH,
                    items = listOf(false, true),
                    selected = isPm,
                    onSelect = { emit(it, selectedHour, selectedMinute) },
                    label = { stringResource(if (it) R.string.plan_wheel_meridiem_pm else R.string.plan_wheel_meridiem_am) },
                )
                WheelColumn(
                    width = REMINDER_COLUMN_WIDTH,
                    items = REMINDER_HOUR_OPTIONS,
                    selected = selectedHour,
                    onSelect = { emit(isPm, it, selectedMinute) },
                    label = { stringResource(R.string.plan_wheel_hour_number, it) },
                )
                WheelColumn(
                    width = REMINDER_COLUMN_WIDTH,
                    items = REMINDER_MINUTE_OPTIONS,
                    selected = selectedMinute,
                    onSelect = { emit(isPm, selectedHour, it) },
                    label = { stringResource(R.string.plan_wheel_minute_two_digit, it) },
                )
            }
        }
    }
}

@Composable
private fun <T> WheelColumn(
    width: Dp,
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
) {
    UntangleWheelPicker(
        items = items,
        selected = selected,
        onSelect = onSelect,
        modifier = Modifier.width(width).height(WHEEL_POPUP_HEIGHT),
        showHighlight = false,
    ) { item, isSelected ->
        Text(
            text = label(item),
            style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
            color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.alternative,
        )
    }
}

/** 12시간제 시 숫자 — 0시·12시가 둘 다 "12시"라 나머지 연산만으로는 나오지 않는다. */
private fun clockHour12(time: LocalTime): Int = (time.hour % 12).let { if (it == 0) 12 else it }

private fun isAfternoon(time: LocalTime): Boolean = time.hour >= 12

@Composable
internal fun reminderLabel(time: LocalTime): String = stringResource(
    if (isAfternoon(time)) R.string.plan_edit_reminder_time_pm else R.string.plan_edit_reminder_time_am,
    clockHour12(time),
    time.minute,
)
