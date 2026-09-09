package com.untangle.core.ui.component

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.untangle.core.designsystem.component.UntangleWheelPicker
import com.untangle.core.designsystem.theme.UntangleTheme

private val WHEEL_POPUP_WIDTH = 180.dp
private val WHEEL_POPUP_HEIGHT = 272.dp

/**
 * 수정 시트의 소요시간 Pill 앵커 팝업 — [ESTIMATE_WHEEL_PRESETS]를 [UntangleWheelPicker]에 실어
 * 보내는 얇은 래퍼. Figma [Window] Wheel `732:514`.
 *
 * `DropdownMenu`(`AttributeDropdownMenu` 참고)가 아니라 `Popup`을 쓴다 — `DropdownMenu`는 내부
 * `Column`에 `.width(IntrinsicSize.Max)` + `.verticalScroll(...)`을 강제하는데, `LazyColumn`은
 * intrinsic 측정을 지원하지 않아 크래시하고 `verticalScroll`은 자식을 무제한 높이로 측정해
 * [UntangleWheelPicker]의 `BoxWithConstraints`가 220dp 기본값으로 폴백해 버린다.
 */
@Composable
fun EstimateWheelPopup(
    minutes: Int?,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    Popup(
        alignment = Alignment.BottomStart,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier.width(WHEEL_POPUP_WIDTH).height(WHEEL_POPUP_HEIGHT),
            shape = UntangleTheme.shapes.card,
            color = UntangleTheme.colors.background.basic,
            shadowElevation = UntangleTheme.dimens.popElevation,
        ) {
            val selected = minutes?.takeIf { it in ESTIMATE_WHEEL_PRESETS } ?: ESTIMATE_WHEEL_PRESETS.first()
            UntangleWheelPicker(
                items = ESTIMATE_WHEEL_PRESETS,
                selected = selected,
                onSelect = onSelect,
            ) { item, isSelected ->
                Text(
                    text = estimateLabel(item),
                    style = if (isSelected) UntangleTheme.typography.subtitle1 else UntangleTheme.typography.body2,
                    color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.assistive,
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
                    color = if (isSelected) UntangleTheme.colors.label.strong else UntangleTheme.colors.label.assistive,
                )
            }
        }
    }
}
