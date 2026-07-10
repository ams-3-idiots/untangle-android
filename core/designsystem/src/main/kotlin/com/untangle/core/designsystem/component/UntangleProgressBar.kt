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
 * Linear progress bar (DESIGN-SPEC(TEA-293) §5): a 6dp pill track in `background.darkgray` with
 * a `primary` fill — the "오늘의 진행" indicator next to the "10/10" counter. Stateless:
 * the caller owns the [progress] fraction.
 *
 * @param progress fill fraction in `0f..1f` (values outside are coerced).
 */
@Composable
fun UntangleProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    trackColor: Color = UntangleTheme.colors.background.darkgray,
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
