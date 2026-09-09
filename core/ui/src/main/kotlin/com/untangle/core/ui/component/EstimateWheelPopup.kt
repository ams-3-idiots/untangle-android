package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme

private val WHEEL_POPUP_WIDTH = 180.dp
private val WHEEL_POPUP_HEIGHT = 272.dp

/**
 * 수정 시트의 소요시간 Pill 앵커 팝업 — [ESTIMATE_WHEEL_PRESETS]를 [UntangleWheelPicker]에 실어
 * 보내는 얇은 래퍼. Figma [Window] Wheel `732:514`.
 *
 * 휠을 고정 크기 `Box`로 감싸는 것이 `DropdownMenu`를 쓰기 위한 조건이다 — 메뉴 내부 `Column`이
 * 강제하는 `.width(IntrinsicSize.Max)`와 `.verticalScroll(...)`이 그대로 내려가면 `LazyColumn`이
 * intrinsic 측정을 지원하지 않아 크래시하고, 무제한 높이 측정이 휠의 `BoxWithConstraints`를 220dp
 * 기본값으로 폴백시킨다. 고정 크기 `Box`가 그 두 질의를 자기 값으로 끊는다.
 */
@Composable
fun EstimateWheelPopup(
    minutes: Int?,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismissRequest,
        shape = UntangleTheme.shapes.card,
        containerColor = UntangleTheme.colors.background.basic,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.width(WHEEL_POPUP_WIDTH).height(WHEEL_POPUP_HEIGHT)) {
            val selected = minutes?.takeIf { it in ESTIMATE_WHEEL_PRESETS } ?: ESTIMATE_WHEEL_PRESETS.first()
            UntangleWheelPicker(
                items = ESTIMATE_WHEEL_PRESETS,
                selected = selected,
                onSelect = onSelect,
            ) { item, isSelected ->
                Text(
                    text = estimateLabel(item),
                    style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
                    color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.alternative,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EstimateWheelPopupPreview() {
    UntangleTheme {
        Surface(
            modifier = Modifier.width(WHEEL_POPUP_WIDTH).height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            UntangleWheelPicker(
                items = ESTIMATE_WHEEL_PRESETS,
                selected = 30,
                onSelect = {},
            ) { item, isSelected ->
                Text(
                    text = estimateLabel(item),
                    style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
                    color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.alternative,
                )
            }
        }
    }
}
