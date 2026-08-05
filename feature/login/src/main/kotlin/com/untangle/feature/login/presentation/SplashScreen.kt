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
import com.untangle.core.ui.TrackScreenViewEvent

@Composable
internal fun SplashScreen(
    modifier: Modifier = Modifier,
) {
    // 백스택 목적지가 아니라 app의 screen_view에 잡히지 않는다.
    TrackScreenViewEvent(screenName = "splash")
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(UntangleTheme.colors.background.basic),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // TangleFace는 정사각형을 채우므로 원형 클립은 호출부 몫이다.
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
