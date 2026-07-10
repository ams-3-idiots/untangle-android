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
 * Colour variants for [UntangleIconButton] (TEA-293 atom restructure, contract §2):
 * [Solid] `primary.normal`+`staticWhite` (FAB/send-type — Btn/Send `112:716` Default가
 * `primary.normal`이라 디자인상 send는 Solid 대응), [Deep] `primary.dark`+`staticWhite`,
 * [Neutral] `background.darkgray`+`label.strong` (quiet attach/utility), [Plain] transparent+`label.neutral`.
 */
enum class UntangleIconButtonStyle { Solid, Deep, Neutral, Plain }

/**
 * Shape axis for [UntangleIconButton] (#99/#100 — Figma "[Component] Btn/Icon" 정본):
 * [Circle] is the pre-existing round button (FAB / send / plus — geometry driven by the
 * [UntangleIconButton] `size` param, background from [UntangleIconButtonStyle]).
 * [Box] is the Btn/Icon 44×44 white rounded square (`shapes.sm` r10, `background.basic`
 * fill — designer Q2, user-confirmed): a quiet utility button (overflow/attach/etc.). Box
 * is a fixed 44dp square and always white — it ignores `size` and the style's background,
 * while the style still tints the glyph foreground (axes stay combinable).
 */
enum class UntangleIconButtonShape { Circle, Box }

/**
 * The generic icon button (TEA-293 atom restructure — absorbs the old
 * `UntangleCircleIconButton` and `UntangleFab`). [shape] picks the geometry: the default
 * [UntangleIconButtonShape.Circle] is the round button (0.95 press-shrink, glyph half the
 * diameter), [UntangleIconButtonShape.Box] the 44×44 white rounded-square Btn/Icon 정본.
 *
 * `enabled = false` now renders the Btn/Send `112:716` State=Disable treatment (#97):
 * coloured solids ([Solid]/[Deep]) swap the background to `label.disable` and keep the
 * `staticWhite` glyph; [Neutral]/[Plain] have no designed disable state yet and fall
 * back to muting only the glyph to `label.disable`. Design also colours Pressed
 * (`primary.strong`) — the atom intentionally keeps the press-shrink motion instead
 * (Untangle motion convention, #97 판단).
 *
 * Glow shadows are intentionally NOT part of this primitive — FAB-type usages add
 * one at the call site, e.g. the old FAB's periwinkle glow was
 * `Modifier.shadow(elevation = dimens.fabElevation, shape = CircleShape,
 * spotColor = colors.primary.normal, ambientColor = colors.primary.normal)` before `size`/`clip`.
 *
 * @param icon the glyph to centre inside the button.
 * @param onClick invoked on tap.
 * @param contentDescription a11y label for the glyph (null for decorative use).
 * @param style colour variant; also tints the glyph for [UntangleIconButtonShape.Box].
 * @param shape geometry; defaults to [UntangleIconButtonShape.Circle].
 * @param size circle diameter (Circle only); defaults to 40dp (= Btn/Send `112:716`) — pass
 * `dimens.sendButton` (48) for the send circle or `dimens.fabSize` (64) for the FAB usage.
 * Ignored when [shape] is [UntangleIconButtonShape.Box] (fixed 44×44).
 * @param enabled when false, blocks clicks and renders the disable colour spec above.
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

/**
 * Circle keeps the requested [requestedSize] and a full [CircleShape]; Box is a fixed
 * 44×44 square with `shapes.sm` (r10) corners (Btn/Icon 정본, designer Q2 — user-confirmed).
 */
private fun UntangleIconButtonShape.geometry(shapes: UntangleShapes, requestedSize: Dp): IconButtonGeometry =
    when (this) {
        UntangleIconButtonShape.Circle -> IconButtonGeometry(CircleShape, requestedSize)
        UntangleIconButtonShape.Box -> IconButtonGeometry(shapes.sm, 44.dp)
    }

/**
 * Resolve (background, foreground) for an icon button style. Disabled specs (#97):
 * Btn/Send `112:716` State=Disable defines the coloured-solid treatment
 * (`label.disable` 배경 + `staticWhite` 글리프) — applied to [UntangleIconButtonStyle.Solid]
 * (send의 디자인 대응) and, 동일 유채색 solid이므로, [UntangleIconButtonStyle.Deep].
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
            // Box shape (#99/#100 Btn/Icon) — 44×44 white rounded square, glyph tinted by style.
            UntangleIconButton(
                icon = UntangleIcons.MeatballHorizontal,
                onClick = {},
                style = UntangleIconButtonStyle.Neutral,
                shape = UntangleIconButtonShape.Box,
            )
            // Disabled (#97 Btn/Send State=Disable) — label.disable 배경 + staticWhite 글리프.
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
