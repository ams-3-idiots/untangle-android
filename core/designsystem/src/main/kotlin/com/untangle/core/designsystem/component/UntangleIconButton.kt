package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleColors
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Colour variants for [UntangleIconButton] (TEA-293 atom restructure, contract §2):
 * [Solid] `primary.normal`+`staticWhite` (FAB-type), [Deep] `primary.dark`+`staticWhite` (send-type),
 * [Neutral] `background.darkgray`+`label.strong` (quiet attach/utility), [Plain] transparent+`label.neutral`.
 */
enum class UntangleIconButtonStyle { Solid, Deep, Neutral, Plain }

/**
 * The generic circular icon button (TEA-293 atom restructure — absorbs the old
 * `UntangleCircleIconButton` and `UntangleFab`). Circle shape, 0.95 press-shrink,
 * glyph sized to half the diameter.
 *
 * Glow shadows are intentionally NOT part of this primitive — FAB-type usages add
 * one at the call site, e.g. the old FAB's periwinkle glow was
 * `Modifier.shadow(elevation = dimens.fabElevation, shape = CircleShape,
 * spotColor = colors.primary.normal, ambientColor = colors.primary.normal)` before `size`/`clip`.
 *
 * @param icon the glyph to centre inside the circle.
 * @param onClick invoked on tap.
 * @param contentDescription a11y label for the glyph (null for decorative use).
 * @param size circle diameter; defaults to 40dp — pass `dimens.sendButton` (48) for
 * the send circle or `dimens.fabSize` (64) for the FAB usage.
 */
@Composable
fun UntangleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    style: UntangleIconButtonStyle = UntangleIconButtonStyle.Neutral,
    size: Dp = 40.dp,
    enabled: Boolean = true,
) {
    val (background, foreground) = style.spec(UntangleTheme.colors)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScaleClickable(onClick = onClick, enabled = enabled)
            .size(size)
            .clip(CircleShape)
            .background(background),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = foreground,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** Resolve (background, foreground) for an icon button style. */
private fun UntangleIconButtonStyle.spec(c: UntangleColors): Pair<Color, Color> = when (this) {
    UntangleIconButtonStyle.Solid -> c.primary.normal to c.staticWhite
    UntangleIconButtonStyle.Deep -> c.primary.dark to c.staticWhite
    UntangleIconButtonStyle.Neutral -> c.background.darkgray to c.label.strong
    UntangleIconButtonStyle.Plain -> Color.Transparent to c.label.neutral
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
                icon = Icons.Filled.AutoAwesome,
                onClick = {},
                contentDescription = "AI 코플래너 열기",
                style = UntangleIconButtonStyle.Solid,
                size = UntangleTheme.dimens.fabSize,
            )
            UntangleIconButton(
                icon = Icons.AutoMirrored.Filled.Send,
                onClick = {},
                contentDescription = "보내기",
                style = UntangleIconButtonStyle.Deep,
                size = UntangleTheme.dimens.sendButton,
            )
            UntangleIconButton(
                icon = Icons.Filled.Add,
                onClick = {},
                contentDescription = "추가",
            )
            UntangleIconButton(
                icon = Icons.Filled.MoreHoriz,
                onClick = {},
                style = UntangleIconButtonStyle.Plain,
            )
        }
    }
}
