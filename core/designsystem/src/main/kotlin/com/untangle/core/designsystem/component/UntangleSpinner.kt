package com.untangle.core.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Indeterminate circular spinner — the "still working" counterpart to
 * [UntangleProgressBar] (which is determinate-only and untouched). A thin themed
 * wrapper over M3 [CircularProgressIndicator] with a transparent track; the caller
 * controls the footprint via [size] / [modifier].
 *
 * @param color the sweeping arc colour; defaults to `primary`.
 * @param size the spinner diameter (default 32dp).
 * @param strokeWidth the arc thickness (default 3dp).
 */
@Composable
fun UntangleSpinner(
    modifier: Modifier = Modifier,
    color: Color = UntangleTheme.colors.primary.normal,
    size: Dp = 32.dp,
    strokeWidth: Dp = 3.dp,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = color,
        strokeWidth = strokeWidth,
        trackColor = Color.Transparent,
    )
}

@Preview(showBackground = true)
@Composable
private fun UntangleSpinnerPreview() {
    UntangleTheme {
        UntangleSpinner(modifier = Modifier.padding(16.dp))
    }
}
