package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleSpinner
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Centred indeterminate loading state — an [UntangleSpinner] with an optional [message]
 * caption below it [#77]. Sizing / centring comes from the caller's [modifier] (pass
 * `Modifier.fillMaxSize()` to centre in the available space).
 *
 * @param message optional caption shown under the spinner (`body3` / `label.neutral`).
 */
@Composable
fun UntangleLoadingState(
    modifier: Modifier = Modifier,
    message: String? = null,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        UntangleSpinner()
        message?.let {
            Spacer(Modifier.height(UntangleTheme.dimens.space4))
            Text(
                text = it,
                style = UntangleTheme.typography.body3,
                color = UntangleTheme.colors.label.neutral,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleLoadingStatePreview() {
    UntangleTheme {
        UntangleLoadingState(
            modifier = Modifier.fillMaxSize(),
            message = "생각을 정리하고 있어요",
        )
    }
}
