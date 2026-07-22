package com.untangle.feature.login.presentation.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import com.untangle.feature.login.presentation.component.GoogleSignInButton
import com.untangle.feature.login.presentation.component.LegalConsentNotice

/**
 * Stateless login screen (the mandatory gate). Branding (원형 탱글 mascot + title/subtitle) with the
 * [GoogleSignInButton] CTA near the bottom; the button is disabled and a loading indicator
 * shows while [LoginContract.State.isLoading]. Tokens only — the sole raw-colour exception is the
 * Google-branded CTA itself (see [GoogleSignInButton]).
 *
 * Below the CTA, debug builds additionally offer a low-emphasis "개발 계정으로 로그인" text button
 * ([LoginContract.State.devLoginAvailable] — always `false` in release, so it never renders there).
 */
@Composable
internal fun LoginScreen(
    state: LoginContract.State,
    onGoogleSignInClick: () -> Unit,
    onDevSignInClick: () -> Unit,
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

        // 탱글 마스코트 히어로 — TangleFace는 정사각형을 채우므로 홈 FAB과 동일하게
        // 호출부에서 원형 클립 + 페리윙클 글로우를 얹는다(FAB 관례, TodoScreen 참고).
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

        GoogleSignInButton(
            onClick = onGoogleSignInClick,
            enabled = !state.isLoading,
        )

        // 개발 편의용 진입점(debug 전용) — 실 CTA보다 확실히 낮은 위계로 Text/Assistive·Small.
        if (state.devLoginAvailable) {
            Spacer(Modifier.height(UntangleTheme.dimens.space2))
            UntangleButton(
                text = "개발 계정으로 로그인",
                onClick = onDevSignInClick,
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

/** 히어로 마스코트 지름 — 로그인 화면 1회성(대응 dimens 슬롯 없음). */
private val MASCOT_SIZE = 120.dp

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(),
            onGoogleSignInClick = {},
            onDevSignInClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenLoadingPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(isLoading = true),
            onGoogleSignInClick = {},
            onDevSignInClick = {},
        )
    }
}

/** Debug 빌드에서만 나타나는 개발 계정 진입점 포함 상태. */
@Preview(showBackground = true)
@Composable
private fun LoginScreenDevLoginPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(devLoginAvailable = true),
            onGoogleSignInClick = {},
            onDevSignInClick = {},
        )
    }
}
