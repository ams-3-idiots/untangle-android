package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Linear progress bar (Figma [Component] Etc/Progress `110:1291`, #97): a pill track in
 * `background.gray` with a `primary.normal` fill. Stateless: the caller owns the
 * [progress] fraction.
 *
 * NOTE(#97): the design track is 8dp tall but `dimens.progressTrack` is still 6dp —
 * kept on the token (value update is token-owner territory; reported as a deviation).
 *
 * @param progress fill fraction in `0f..1f` (values outside are coerced).
 */
@Composable
fun UntangleProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    trackColor: Color = UntangleTheme.colors.background.gray,
    fillColor: Color = UntangleTheme.colors.primary.normal,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(UntangleTheme.dimens.progressTrack)
            .clip(UntangleTheme.shapes.pill)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .clip(UntangleTheme.shapes.pill)
                .background(fillColor),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleProgressBarPreview() {
    UntangleTheme {
        UntangleProgressBar(
            progress = 0.7f,
            modifier = Modifier.padding(16.dp),
        )
    }
}
