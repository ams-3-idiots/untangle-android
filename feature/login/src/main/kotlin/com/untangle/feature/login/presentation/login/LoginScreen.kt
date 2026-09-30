package com.untangle.feature.login.presentation.login

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.component.UntangleLoadingDots
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R
import com.untangle.feature.login.presentation.component.LegalConsentNotice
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

    val isLastPage = state.page == INTRO_PAGES.lastIndex
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = UntangleTheme.dimens.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
            userScrollEnabled = !state.isLoading,
        ) { index ->
            IntroPage(INTRO_PAGES[index])
        }

        Spacer(Modifier.height(UntangleTheme.dimens.space4))
        PageDots(pagerState = pagerState)
        Spacer(Modifier.height(UntangleTheme.dimens.space4))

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

        UntangleButton(
            text = stringResource(if (isLastPage) R.string.login_guest_start else R.string.login_intro_next),
            // 넘기는 애니메이션 도중의 재탭은 무시한다 — 애니메이션이 끊기며 중간 장이 정착 값으로 보고되면 뒤로 튄다.
            onClick = if (isLastPage) onGuestStartClick else { { if (!pagerState.isScrollInProgress) onNextClick() } },
            modifier = Modifier.fillMaxWidth(),
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Primary,
            size = UntangleButtonSize.Large,
            enabled = !state.isLoading,
        )

        // 3장 전용 영역도 모든 장에서 자리를 차지한다 — 3장에 도착할 때 생기면 Pager 높이가 줄어 화면이 툭 올라간다.
        // 투명도는 스와이프 진행도를 따르고, 보이지 않는 동안은 탭을 막는다.
        Box {
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = (pagerState.currentPage + pagerState.currentPageOffsetFraction - (INTRO_PAGES.lastIndex - 1))
                            .coerceIn(0f, 1f)
                    }
                    .then(if (isLastPage) Modifier else Modifier.clearAndSetSemantics {}),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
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
            if (!isLastPage) {
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) { detectTapGestures {} },
                )
            }
        }
        Spacer(Modifier.height(UntangleTheme.dimens.space8))
    }
}

@Composable
private fun IntroPage(page: IntroPage) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(page.animation))
        LottieAnimation(
            composition = composition,
            iterations = LottieConstants.IterateForever,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space6))
        Text(
            text = stringResource(page.title),
            style = UntangleTheme.typography.title1,
            color = UntangleTheme.colors.label.strong,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(UntangleTheme.dimens.space3))
        Text(
            text = stringResource(page.body),
            style = UntangleTheme.typography.body1,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PageDots(pagerState: PagerState) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(INTRO_PAGES.size) { index ->
            val selected = index == pagerState.currentPage
            Box(
                modifier = Modifier
                    .height(DOT_SIZE)
                    .width(if (selected) DOT_SELECTED_WIDTH else DOT_SIZE)
                    .clip(CircleShape)
                    .background(
                        if (selected) UntangleTheme.colors.primary.normal else UntangleTheme.colors.label.disable,
                    ),
            )
        }
    }
}

private class IntroPage(val animation: Int, val title: Int, val body: Int)

private val INTRO_PAGES = listOf(
    IntroPage(R.raw.login_intro_1, R.string.login_intro_1_title, R.string.login_intro_1_body),
    IntroPage(R.raw.login_intro_2, R.string.login_intro_2_title, R.string.login_intro_2_body),
    IntroPage(R.raw.login_intro_3, R.string.login_intro_3_title, R.string.login_intro_3_body),
)

private val DOT_SIZE = 8.dp
private val DOT_SELECTED_WIDTH = 24.dp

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
