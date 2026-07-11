package com.untangle.feature.login.presentation.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Stateless login screen (the mandatory gate). Branding (탱글 mascot + title/subtitle) with the
 * "Google로 계속하기" primary CTA near the bottom; the button is disabled and a loading indicator
 * shows while [LoginContract.State.isLoading]. Tokens only — no raw colours / hardcoded styling.
 */
@Composable
internal fun LoginScreen(
    state: LoginContract.State,
    onGoogleSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = UntangleTheme.dimens.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))

        TangleFace(eyesUp = true, size = 120.dp)
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Text(
            text = "생각을 정리하고,\n바로 시작해보세요",
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))
        Text(
            text = "Untangle과 함께 할 일을 잘게 나눠\n오늘 할 하나를 정해요",
            style = UntangleTheme.typography.body1,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))

        // Reserve constant height so the button doesn't jump when the indicator appears/disappears.
        Box(
            modifier = Modifier.height(UntangleTheme.dimens.space6),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isLoading) {
                UntangleLoadingDots()
            }
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space2))

        UntangleButton(
            text = "Google로 계속하기",
            onClick = onGoogleSignInClick,
            enabled = !state.isLoading,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space8))
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    UntangleTheme {
        LoginScreen(state = LoginContract.State(), onGoogleSignInClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenLoadingPreview() {
    UntangleTheme {
        LoginScreen(state = LoginContract.State(isLoading = true), onGoogleSignInClick = {})
    }
}
