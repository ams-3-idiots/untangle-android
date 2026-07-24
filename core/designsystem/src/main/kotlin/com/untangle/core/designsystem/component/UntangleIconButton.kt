package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleShapes
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Colour variants for [UntangleIconButton]: [Solid] `primary.normal`+`staticWhite`
 * (FAB/send — Btn/Send `112:716` Default가 `primary.normal`이라 send의 디자인 대응),
 * [Deep] `primary.dark`+`staticWhite`, [Neutral] `background.darkgray`+`label.strong`
 * (quiet utility), [Plain] transparent+`label.neutral`.
 */
enum class UntangleIconButtonStyle { Solid, Deep, Neutral, Plain }

/**
 * Shape axis for [UntangleIconButton] (Figma "[Component] Btn/Icon" 정본): [Circle] is
 * the round button (geometry driven by `size`, background from the style). [Box] is
 * the Btn/Icon quiet utility square — fixed 44dp and always white (`shapes.sm` r10):
 * it ignores `size` and the style's background, while the style still tints the glyph
 * (axes stay combinable).
 */
enum class UntangleIconButtonShape { Circle, Box }

/**
 * The generic icon button (0.95 press-shrink, glyph half the edge). Design also
 * colours Pressed — the atom intentionally keeps the press-shrink motion instead.
 * Glow shadows are NOT part of this primitive — FAB-type usages add one at the call
 * site (`Modifier.shadow(...)` with primary spot/ambient, before `size`/`clip`).
 *
 * @param contentDescription a11y label for the glyph (null for decorative use).
 * @param size circle diameter (Circle only — Box is fixed 44×44); defaults to 40dp,
 * pass `dimens.sendButton` (48) or `dimens.fabSize` (64) for those usages.
 * @param enabled false renders the disable spec (see [spec]) and blocks clicks.
 */
@Composable
fun UntangleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    style: UntangleIconButtonStyle = UntangleIconButtonStyle.Neutral,
    shape: UntangleIconButtonShape = UntangleIconButtonShape.Circle,
    size: Dp = 40.dp,
    enabled: Boolean = true,
) {
    val (styleBackground, foreground) = style.spec(UntangleTheme.colors, enabled)
    val geometry = shape.geometry(UntangleTheme.shapes, size)
    // Box is the white Btn/Icon square: its fill is fixed white, so the style only tints
    // the glyph. Circle keeps the style-driven background untouched.
    val background = when (shape) {
        UntangleIconButtonShape.Circle -> styleBackground
        UntangleIconButtonShape.Box -> UntangleTheme.colors.background.basic
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .size(geometry.size)
            .clip(geometry.clip)
            .background(background),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = foreground,
            modifier = Modifier.size(geometry.size * 0.5f),
        )
    }
}

/** Resolved geometry (clip shape + edge length) for one [UntangleIconButtonShape]. */
private data class IconButtonGeometry(val clip: Shape, val size: Dp)

private fun UntangleIconButtonShape.geometry(shapes: UntangleShapes, requestedSize: Dp): IconButtonGeometry =
    when (this) {
        UntangleIconButtonShape.Circle -> IconButtonGeometry(CircleShape, requestedSize)
        UntangleIconButtonShape.Box -> IconButtonGeometry(shapes.sm, 44.dp)
    }

/**
 * Resolve (background, foreground) per style. Disabled: Btn/Send `112:716`
 * State=Disable 스펙(`label.disable` 배경 + `staticWhite` 글리프)을 유채색 solid
 * ([Solid]/[Deep])에 적용.
 */
private fun UntangleIconButtonStyle.spec(c: UntangleColors, enabled: Boolean): Pair<Color, Color> = when (this) {
    UntangleIconButtonStyle.Solid ->
        if (enabled) c.primary.normal to c.staticWhite else c.label.disable to c.staticWhite

    UntangleIconButtonStyle.Deep ->
        if (enabled) c.primary.dark to c.staticWhite else c.label.disable to c.staticWhite

    // TODO(디자이너 컴포넌트 시트): Neutral/Plain의 Disable은 미정의 — 글리프만 label.disable로 뮤트 폴백.
    UntangleIconButtonStyle.Neutral ->
        if (enabled) c.background.darkgray to c.label.strong else c.background.darkgray to c.label.disable

    UntangleIconButtonStyle.Plain ->
        if (enabled) Color.Transparent to c.label.neutral else Color.Transparent to c.label.disable
}

@Preview(showBackground = true)
@Composable
private fun UntangleIconButtonPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(8.dp),
        ) {
            UntangleIconButton(
                icon = UntangleIcons.Star,
                onClick = {},
                contentDescription = "AI 코플래너 열기",
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.fabSize,
            )
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = {},
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Deep,
                size = UntangleTheme.dimens.sendButton,
            )
            UntangleIconButton(
                icon = UntangleIcons.Plus,
                onClick = {},
                contentDescription = "추가",
            )
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {},
                style = UntangleIconButtonStyle.Plain,
            )
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {},
                style = UntangleIconButtonStyle.Neutral,
                shape = UntangleIconButtonShape.Box,
            )
            UntangleIconButton(
                icon = UntangleIcons.Send,
                onClick = {},
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Solid,
                enabled = false,
            )
            UntangleIconButton(
                icon = UntangleIcons.Plus,
                onClick = {},
                enabled = false,
            )
        }
    }
}
