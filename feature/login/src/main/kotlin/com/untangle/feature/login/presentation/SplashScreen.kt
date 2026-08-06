package com.untangle.feature.login.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Cold-start splash shown while the persisted session hydrates (gate [LoginGateUiState.Loading]).
 *
 * Stateless by design — `screen_view` is fired by the gate branch that renders this, so the
 * preview below composes without an analytics provider.
 */
@Composable
internal fun SplashScreen(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.basic),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // TangleFace는 정사각형을 채우므로 원형은 호출부 클립(FAB·빈 상태와 동일 관례).
        TangleFace(
            eyesUp = true,
            modifier = Modifier.clip(CircleShape),
            size = 96.dp,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space4))
        Text(
            text = "Untangle",
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        UntangleLoadingDots()
    }
}

@Preview(showBackground = true)
@Composable
private fun SplashScreenPreview() {
    UntangleTheme {
        SplashScreen()
    }
}
