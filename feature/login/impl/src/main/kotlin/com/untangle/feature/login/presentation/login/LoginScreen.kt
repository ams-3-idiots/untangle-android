package com.untangle.feature.login.presentation.login

import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R
import com.untangle.feature.login.presentation.component.INTRO_PAGES
import com.untangle.feature.login.presentation.component.IntroPage
import com.untangle.feature.login.presentation.component.LegalConsentNotice
import com.untangle.feature.login.presentation.component.PageDots
import kotlinx.coroutines.flow.filterNotNull

@Composable
internal fun LoginScreen(
    state: LoginContract.State,
    onNextClick: () -> Unit,
    onPageSettled: (Int) -> Unit,
    onGuestStartClick: () -> Unit,
    onDevStartClick: () -> Unit,
    onTermsClick: () -> Unit,
    onPrivacyClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = state.page) { INTRO_PAGES.size }

    // state.page가 정본이다 — 버튼으로 바뀐 값은 애니메이션으로 따라가고, 스와이프로 정착한 값은 되돌려 보낸다.
    LaunchedEffect(pagerState, state.page) {
        if (pagerState.currentPage != state.page) pagerState.animateScrollToPage(state.page)
    }
    // 스크롤이 멈출 때마다 보고한다 — 넘김 애니메이션을 스와이프로 끊어 원래 장에 돌아오면 settledPage가 그대로라 값만 봐서는 알 수 없다.
    LaunchedEffect(pagerState) {
        snapshotFlow { if (pagerState.isScrollInProgress) null else pagerState.settledPage }
            .filterNotNull()
            .collect(onPageSettled)
    }

    val screenMargin = UntangleTheme.dimens.space6
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            // 위에서부터 고정 간격으로 쌓아 세 장의 버튼 높이를 맞춘다 — 화면이 짧거나 글자가 크면 넘치는 만큼 스크롤된다.
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // dev 진입 버튼이 3장 하단을 차지하는 dev 빌드는 위 여백을 줄여 약관까지 한 화면에 담는다.
        Spacer(Modifier.height(if (state.devSessionAvailable) UntangleTheme.dimens.space2 else UntangleTheme.dimens.space5))
        HorizontalPager(
            state = pagerState,
            // 여백을 Column이 아니라 Pager 안에 둬야 넘기는 장이 화면 끝까지 보인다 — 간격을 여백과 같게 두면 쉬는 동안 옆 장이 비치지 않는다.
            contentPadding = PaddingValues(horizontal = screenMargin),
            pageSpacing = screenMargin,
            // Pager는 최소 폭이 없으면 장 폭으로 줄어들어 가운데 정렬된다.
            modifier = Modifier.fillMaxWidth(),
            userScrollEnabled = !state.isLoading,
        ) { index ->
            IntroPage(INTRO_PAGES[index], isPlaying = pagerState.settledPage == index)
        }

        // 로딩 표시는 설명과 점 사이의 고정 간격 안에 띄운다 — 버튼 위에 자리를 더하면 3장만 버튼이 내려간다.
        Box(
            modifier = Modifier.height(44.dp).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isLoading) {
                UntangleLoadingDots()
            }
        }
        PageDots(pagerState = pagerState)
        Spacer(Modifier.height(UntangleTheme.dimens.space6))

        UntangleButton(
            text = stringResource(if (state.isLastPage) R.string.login_guest_start else R.string.login_intro_next),
            // 넘기는 애니메이션 도중의 재탭은 무시한다 — 애니메이션이 끊기며 중간 장이 정착 값으로 보고되면 뒤로 튄다.
            onClick = if (state.isLastPage) onGuestStartClick else { { if (!pagerState.isScrollInProgress) onNextClick() } },
            modifier = Modifier.padding(horizontal = screenMargin).fillMaxWidth(),
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Primary,
            size = UntangleButtonSize.Large,
            enabled = !state.isLoading,
        )

        AnimatedVisibility(visible = state.isLastPage, modifier = Modifier.padding(horizontal = screenMargin), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // dev flavor 전용 진입점 — 주 CTA와 혼동되지 않게 낮은 위계로 둔다. `auth/test-login`은
                // 멱등이라 QA가 눌러도 계정이 쌓이지 않지만, 실 발급 경로의 회귀는 주 CTA로만 잡힌다.
                if (state.devSessionAvailable) {
                    Spacer(Modifier.height(UntangleTheme.dimens.space2))
                    UntangleButton(
                        text = stringResource(R.string.login_dev_start),
                        onClick = onDevStartClick,
                        style = UntangleButtonStyle.Text,
                        role = UntangleButtonRole.Assistive,
                        size = UntangleButtonSize.Small,
                        enabled = !state.isLoading,
                    )
                }

                Spacer(Modifier.height(UntangleTheme.dimens.space4))
                LegalConsentNotice(onTermsClick = onTermsClick, onPrivacyClick = onPrivacyClick)
            }
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space8))
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(page = 2),
            onNextClick = {},
            onPageSettled = {},
            onGuestStartClick = {},
            onDevStartClick = {},
            onTermsClick = {},
            onPrivacyClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenLoadingPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(page = 2, isLoading = true),
            onNextClick = {},
            onPageSettled = {},
            onGuestStartClick = {},
            onDevStartClick = {},
            onTermsClick = {},
            onPrivacyClick = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenDevSessionPreview() {
    UntangleTheme {
        LoginScreen(
            state = LoginContract.State(page = 2, devSessionAvailable = true),
            onNextClick = {},
            onPageSettled = {},
            onGuestStartClick = {},
            onDevStartClick = {},
            onTermsClick = {},
            onPrivacyClick = {},
        )
    }
}
