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
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Centred indeterminate loading state — the three-dot loader ([UntangleLoadingDots])
 * with an optional [message] caption below it. Sizing / centring comes from the
 * caller's [modifier] (pass `Modifier.fillMaxSize()` to centre in the available space).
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
        UntangleLoadingDots()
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
