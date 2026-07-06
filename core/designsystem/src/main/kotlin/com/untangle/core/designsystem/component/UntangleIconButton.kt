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
 * [Solid] `primary`+white (FAB-type), [Deep] `primaryDeep`+white (send-type),
 * [Neutral] `paperSunk`+`ink` (quiet attach/utility), [Plain] transparent+`inkSoft`.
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
 * spotColor = colors.primary, ambientColor = colors.primary)` before `size`/`clip`.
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
    UntangleIconButtonStyle.Solid -> c.primary to c.white
    UntangleIconButtonStyle.Deep -> c.primaryDeep to c.white
    UntangleIconButtonStyle.Neutral -> c.paperSunk to c.ink
    UntangleIconButtonStyle.Plain -> Color.Transparent to c.inkSoft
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
