package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.designsystem.theme.UntangleTypography

/**
 * Fill treatment axis for [UntangleButton] — see [spec] for the fallback policy on
 * not-yet-designed combinations.
 */
enum class UntangleButtonStyle { Solid, Outlined, Text }

/** Emphasis / colour role axis for [UntangleButton]. */
enum class UntangleButtonRole { Primary, Secondary, Assistive }

/**
 * Size axis for [UntangleButton]: Large 56dp/`button1`, Medium 48dp/`button2`,
 * Small 40dp/`subtitle2` (horizontal padding 24/20/16).
 */
enum class UntangleButtonSize { Large, Medium, Small }

/**
 * The generic pill text button — 3-axis variants ([UntangleButtonStyle] x
 * [UntangleButtonRole] x [UntangleButtonSize]). Pill shape, 0.95 press-shrink,
 * optional 18dp leading icon.
 *
 * @param enabled false renders the disable spec (see [spec]) and blocks clicks.
 */
@Composable
fun UntangleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UntangleButtonStyle = UntangleButtonStyle.Solid,
    role: UntangleButtonRole = UntangleButtonRole.Primary,
    size: UntangleButtonSize = UntangleButtonSize.Large,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colorSpec = spec(style, role, UntangleTheme.colors, enabled)
    val sizeSpec = size.spec(UntangleTheme.dimens, UntangleTheme.typography)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2, Alignment.CenterHorizontally),
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .height(sizeSpec.height)
            .clip(UntangleTheme.shapes.pill)
            .background(colorSpec.background)
            .then(
                if (colorSpec.border != null) {
                    Modifier.border(UntangleTheme.dimens.hairline, colorSpec.border, UntangleTheme.shapes.pill)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = sizeSpec.horizontalPadding),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = colorSpec.foreground,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            color = colorSpec.foreground,
            style = sizeSpec.textStyle,
        )
    }
}

private data class ButtonColorSpec(val background: Color, val foreground: Color, val border: Color?)

/**
 * Resolve the colour spec for a style x role combination; unused combinations fall
 * back to the nearest implemented spec pending the designer component sheet.
 *
 * Disabled: 유채색 solid는 Btn/Send `112:716` State=Disable 스펙(`label.disable` 배경 +
 * `staticWhite` 라벨)을 따르고, 무채/투명 전열은 라벨만 `label.disable`로 뮤트한다
 * ([UntangleIconButton]과 같은 처리).
 */
private fun spec(
    style: UntangleButtonStyle,
    role: UntangleButtonRole,
    c: UntangleColors,
    enabled: Boolean,
): ButtonColorSpec =
    when (style) {
        UntangleButtonStyle.Solid -> when (role) {
            UntangleButtonRole.Primary ->
                if (enabled) {
                    ButtonColorSpec(c.primary.normal, c.staticWhite, null)
                } else {
                    ButtonColorSpec(c.label.disable, c.staticWhite, null)
                }

            UntangleButtonRole.Secondary ->
                if (enabled) {
                    ButtonColorSpec(c.background.lightViolet, c.primary.dark, null)
                } else {
                    ButtonColorSpec(c.label.disable, c.staticWhite, null)
                }

            // TODO(디자이너 컴포넌트 시트): Assistive의 Disable은 미정의 — 배경 유지·라벨만 뮤트 폴백.
            UntangleButtonRole.Assistive ->
                if (enabled) {
                    ButtonColorSpec(c.background.darkgray, c.label.strong, c.border)
                } else {
                    ButtonColorSpec(c.background.darkgray, c.label.disable, c.border)
                }
        }

        // TODO(디자이너 컴포넌트 시트): Outlined 전열은 아직 사용처가 없다 — 시트 확정 전까지 Solid spec 폴백.
        UntangleButtonStyle.Outlined -> spec(UntangleButtonStyle.Solid, role, c, enabled)

        // TODO(디자이너 컴포넌트 시트): Text의 Disable은 미정의 — 라벨만 뮤트 폴백.
        UntangleButtonStyle.Text -> when (role) {
            UntangleButtonRole.Assistive ->
                ButtonColorSpec(Color.Transparent, if (enabled) c.label.neutral else c.label.disable, null)
            // TODO(디자이너 컴포넌트 시트): Text/Primary·Text/Secondary는 아직 사용처가 없다 — Text/Assistive spec 폴백.
            UntangleButtonRole.Primary, UntangleButtonRole.Secondary ->
                ButtonColorSpec(Color.Transparent, if (enabled) c.label.neutral else c.label.disable, null)
        }
    }

private data class ButtonSizeSpec(val height: Dp, val horizontalPadding: Dp, val textStyle: TextStyle)

/** Resolve height / horizontal padding / text style for a size (56/48/40, 24/20/16). */
private fun UntangleButtonSize.spec(d: UntangleDimens, t: UntangleTypography): ButtonSizeSpec = when (this) {
    UntangleButtonSize.Large -> ButtonSizeSpec(height = 56.dp, horizontalPadding = d.space6, textStyle = t.button1)
    UntangleButtonSize.Medium -> ButtonSizeSpec(height = 48.dp, horizontalPadding = d.space5, textStyle = t.button2)
    UntangleButtonSize.Small -> ButtonSizeSpec(height = 40.dp, horizontalPadding = d.space4, textStyle = t.subtitle2)
}

@Preview(showBackground = true)
@Composable
private fun UntangleButtonPreview() {
    UntangleTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleButton(text = "이대로 적용", onClick = {})
            UntangleButton(
                text = "저장",
                onClick = {},
                role = UntangleButtonRole.Secondary,
                size = UntangleButtonSize.Medium,
            )
            UntangleButton(
                text = "수정",
                onClick = {},
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Medium,
            )
            UntangleButton(
                text = "건너뛰기",
                onClick = {},
                style = UntangleButtonStyle.Text,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Small,
            )
            UntangleButton(
                text = "제출",
                onClick = {},
                size = UntangleButtonSize.Medium,
                enabled = false,
            )
            UntangleButton(
                text = "개발 계정으로 로그인",
                onClick = {},
                style = UntangleButtonStyle.Text,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Small,
                enabled = false,
            )
        }
    }
}
