package com.untangle.feature.login.presentation.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.TangleFace
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R
import com.untangle.feature.login.presentation.component.GoogleSignInButton
import com.untangle.feature.login.presentation.component.LegalConsentNotice

@Composable
internal fun LoginScreen(
    state: LoginContract.State,
    onGuestStartClick: () -> Unit,
    onGoogleSignInClick: () -> Unit,
    onTestSignInClick: () -> Unit,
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

        // TangleFace는 정사각형을 채우므로 원형 클립은 호출부 몫이다.
        TangleFace(
            eyesUp = true,
            modifier = Modifier
                .shadow(
                    elevation = UntangleTheme.dimens.fabElevation,
                    shape = CircleShape,
                    spotColor = UntangleTheme.colors.primary.normal,
                    ambientColor = UntangleTheme.colors.primary.normal,
                )
                .clip(CircleShape),
            size = MASCOT_SIZE,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Text(
            text = stringResource(R.string.login_hero_title),
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))
        Text(
            text = stringResource(R.string.login_hero_subtitle),
            style = UntangleTheme.typography.body1,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))

        // 높이를 고정해 로딩 표시가 나타나고 사라질 때 버튼이 튀지 않게 한다.
        Box(
            modifier = Modifier.height(UntangleTheme.dimens.space6),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isLoading) {
                UntangleLoadingDots()
            }
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space2))

        // 이 화면의 주 CTA — 계정 없이 바로 시작한다.
        UntangleButton(
            text = stringResource(R.string.login_guest_start),
            onClick = onGuestStartClick,
            modifier = Modifier.fillMaxWidth(),
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Primary,
            size = UntangleButtonSize.Large,
            enabled = !state.isLoading,
        )

        Spacer(Modifier.height(UntangleTheme.dimens.space2))

        GoogleSignInButton(
            onClick = onGoogleSignInClick,
            enabled = !state.isLoading,
        )

        // dev flavor 전용 진입점 — 실 CTA와 혼동되지 않게 낮은 위계로 둔다.
        if (state.testLoginAvailable) {
            Spacer(Modifier.height(UntangleTheme.dimens.space2))
            UntangleButton(
                text = stringResource(R.string.login_dev_sign_in),
                onClick = onTestSignInClick,
                style = UntangleButtonStyle.Text,
                role = UntangleButtonRole.Assistive,
                size = UntangleButtonSize.Small,
                enabled = !state.isLoading,
            )
        }

        Spacer(Modifier.height(UntangleTheme.dimens.space4))
        LegalConsentNotice()
        Spacer(Modifier.height(UntangleTheme.dimens.space8))
    }
}

private val MASCOT_SIZE = 120.dp

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(),
            onGuestStartClick = {},
            onGoogleSignInClick = {},
            onTestSignInClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenLoadingPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(isLoading = true),
            onGuestStartClick = {},
            onGoogleSignInClick = {},
            onTestSignInClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenTestLoginPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(testLoginAvailable = true),
            onGuestStartClick = {},
            onGoogleSignInClick = {},
            onTestSignInClick = {},
        )
    }
}
