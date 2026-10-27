package com.untangle.feature.login.presentation.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.AsyncUpdates
import com.airbnb.lottie.RenderMode
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R

@Composable
internal fun IntroPage(page: IntroPage, isPlaying: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val resources = LocalContext.current.resources
        val configuration = LocalConfiguration.current
        val animation = remember(resources, configuration, page.animationIndex) {
            val animations = resources.obtainTypedArray(R.array.login_intro_animations)
            try {
                animations.getResourceId(page.animationIndex, 0)
            } finally {
                animations.recycle()
            }
        }
        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(animation))
        // 남는 높이를 채우게 두면 화면 높이에 따라 아래 간격이 달라진다 — 애니메이션 캔버스(354×460) 비율로 고정한다.
        LottieAnimation(
            composition = composition,
            isPlaying = isPlaying,
            iterations = LottieConstants.IterateForever,
            asyncUpdates = AsyncUpdates.ENABLED,
            // 마스크가 4개를 넘는 파일이라 AUTOMATIC이면 메인 스레드 소프트웨어 렌더링으로 떨어진다.
            renderMode = RenderMode.HARDWARE,
            // true면 그림자가 붙은 precomp를 Android 12(API 31) 이하에서 매 프레임 CPU 비트맵으로 그린다.
            applyShadowToLayers = false,
            modifier = Modifier.fillMaxWidth().aspectRatio(354f / 460f),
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
            style = UntangleTheme.typography.body4,
            color = UntangleTheme.colors.label.neutral,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun PageDots(pagerState: PagerState) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(UntangleTheme.dimens.space1),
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

internal class IntroPage(
    val animationIndex: Int,
    val title: Int,
    val body: Int,
)

internal val INTRO_PAGES = listOf(
    IntroPage(
        0,
        R.string.login_intro_1_title,
        R.string.login_intro_1_body,
    ),
    IntroPage(
        1,
        R.string.login_intro_2_title,
        R.string.login_intro_2_body,
    ),
    IntroPage(
        2,
        R.string.login_intro_3_title,
        R.string.login_intro_3_body,
    ),
)

private val DOT_SIZE = 6.dp
private val DOT_SELECTED_WIDTH = 20.dp
