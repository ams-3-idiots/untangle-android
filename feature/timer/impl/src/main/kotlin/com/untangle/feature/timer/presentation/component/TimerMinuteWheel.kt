package com.untangle.feature.timer.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import java.text.NumberFormat
import com.untangle.core.ui.component.appLocale
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.timer.presentation.DURATION_MINUTES

private val MINUTE_OPTIONS: List<Int> = DURATION_MINUTES.toList()

private val WHEEL_ITEM_HEIGHT = 40.dp
private val WHEEL_PICKER_HEIGHT = WHEEL_ITEM_HEIGHT * 5
private val WHEEL_HEIGHT = 262.dp
private val HIGHLIGHT_WIDTH = 168.dp
/** 가운데 정렬 숫자의 오른쪽에 '분'을 세우는 거리 — 24sp 숫자 두 자리와 겹치지 않는 값. */
private val UNIT_LABEL_OFFSET = 30.dp

@Composable
internal fun TimerMinuteWheel(
    minutes: Int,
    onSelect: (Int) -> Unit,
    unitLabel: String,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(WHEEL_HEIGHT),
    ) {
        // 휠 내장 띠는 열 전체 폭·pill이라 이 화면의 띠와 다르다 — 부모가 직접 그린다.
        Box(
            modifier = Modifier
                .size(width = HIGHLIGHT_WIDTH, height = WHEEL_ITEM_HEIGHT)
                .background(UntangleTheme.colors.label.disable, UntangleTheme.shapes.sm),
        )
        UntangleWheelPicker(
            items = MINUTE_OPTIONS,
            selected = minutes,
            onSelect = onSelect,
            // 피커 높이가 보이는 칸 수를 정한다 — 바깥 자리 높이를 그대로 주면 다섯 칸이 깨진다.
            modifier = Modifier.fillMaxWidth().height(WHEEL_PICKER_HEIGHT)
                .offset(x = -UntangleTheme.dimens.space3),
            showHighlight = false,
            itemHeight = WHEEL_ITEM_HEIGHT,
            // 페이드를 끈다 — 링 안에서 열리므로 가장자리를 덮으면 링 테두리가 끊겨 보인다.
            fadeColor = Color.Transparent,
        ) { item, isSelected ->
            Text(
                text = NumberFormat.getIntegerInstance(appLocale()).format(item),
                style = UntangleTheme.typography.title1,
                color = if (isSelected) {
                    UntangleTheme.colors.label.strong
                } else {
                    UntangleTheme.colors.label.assistive
                },
            )
        }
        Text(
            text = unitLabel,
            style = UntangleTheme.typography.title2,
            color = UntangleTheme.colors.label.strong,
            modifier = Modifier.offset(x = UNIT_LABEL_OFFSET),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerMinuteWheelPreview() {
    UntangleTheme {
        Box(
            modifier = Modifier
                .background(UntangleTheme.colors.background.gray)
                .padding(UntangleTheme.dimens.space4),
        ) {
            // 링 안에서 열리는 컴포넌트라 링과 함께 봐야 가장자리가 겹치는지 보인다.
            TimerRing(progress = 0f, color = UntangleTheme.colors.primary.strong) {
                TimerMinuteWheel(
                    minutes = 25,
                    onSelect = {},
                    unitLabel = "분",
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}
