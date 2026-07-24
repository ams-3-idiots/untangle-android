package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Tinted icon circle: a soft tinted disc with a coloured glyph. Purely decorative and
 * non-interactive; [contentColor] is provided to the [content] slot via
 * [LocalContentColor] so a plain `Icon` picks it up.
 */
@Composable
fun UntangleIconCircle(
    modifier: Modifier = Modifier,
    backgroundColor: Color = UntangleTheme.colors.background.lightViolet,
    contentColor: Color = UntangleTheme.colors.primary.normal,
    size: Dp = UntangleTheme.dimens.iconTile,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor, content = content)
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleIconCirclePreview() {
    UntangleTheme {
        UntangleIconCircle {
            Icon(
                imageVector = UntangleIcons.Star,
                contentDescription = null,
            )
        }
    }
}
