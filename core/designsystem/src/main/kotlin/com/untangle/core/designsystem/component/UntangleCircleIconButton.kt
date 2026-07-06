package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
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

/** Colour variants for [UntangleCircleIconButton] (DESIGN-SPEC(TEA-293) §5). */
enum class UntangleCircleIconButtonStyle { Neutral, Primary }

/**
 * Circular icon button (DESIGN-SPEC(TEA-293) §5): part of the circle motif — input-bar
 * attach/send buttons, sheet actions. [UntangleCircleIconButtonStyle.Neutral] is the
 * quiet `paperSunk` circle with an `ink` glyph; [UntangleCircleIconButtonStyle.Primary]
 * is the `primaryDeep` send-style circle with a white glyph. 0.95 press-shrink.
 *
 * @param icon the glyph to centre inside the circle.
 * @param onClick invoked on tap.
 * @param contentDescription a11y label for the glyph (null for decorative use).
 * @param size circle diameter; defaults to 40dp, pass `dimens.sendButton` for the 48dp send.
 */
@Composable
fun UntangleCircleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    style: UntangleCircleIconButtonStyle = UntangleCircleIconButtonStyle.Neutral,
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
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Resolve (background, foreground) for a circle icon button style. */
private fun UntangleCircleIconButtonStyle.spec(c: UntangleColors): Pair<Color, Color> = when (this) {
    UntangleCircleIconButtonStyle.Neutral -> c.paperSunk to c.ink
    UntangleCircleIconButtonStyle.Primary -> c.primaryDeep to c.white
}

@Preview(showBackground = true)
@Composable
private fun UntangleCircleIconButtonPreview() {
    UntangleTheme {
        UntangleCircleIconButton(
            icon = Icons.Filled.Add,
            onClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleCircleIconButtonPrimaryPreview() {
    UntangleTheme {
        UntangleCircleIconButton(
            icon = Icons.AutoMirrored.Filled.Send,
            onClick = {},
            contentDescription = "보내기",
            style = UntangleCircleIconButtonStyle.Primary,
            size = UntangleTheme.dimens.sendButton,
        )
    }
}
