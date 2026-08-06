package com.untangle.feature.login.presentation.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R

/**
 * 색·로고는 Untangle 브랜드가 아니라 **Google 상표 규정값**이라 디자인 토큰으로 치환 금지 —
 * 디자이너가 primary 램프를 바꿔도 이 버튼은 따라 변하면 안 된다. 아래 raw Color 상수는
 * `compose-component` §3 "raw Color 금지"의 문서화된 예외이니 다른 컴포넌트에 복사하지 말 것.
 */
@Composable
internal fun GoogleSignInButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        // press-shrink은 자기 **뒤**에 오는 것만 감싼다 — 배경·보더가 함께 줄어들도록
        // `pressScaleClickable`이 clip/background/border 앞에 온다(`UntangleIconButton`과 같은 순서).
        modifier = modifier
            .fillMaxWidth()
            .height(BUTTON_HEIGHT)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .pressScaleClickable(
                onClick = onClick,
                pressedScale = UntangleDimens.PRESS_SCALE_CONTROL,
                enabled = enabled,
                role = Role.Button,
            )
            .clip(UntangleTheme.shapes.pill)
            .background(GOOGLE_BUTTON_SURFACE)
            .border(BorderStroke(1.dp, GOOGLE_BUTTON_BORDER), UntangleTheme.shapes.pill)
            .padding(horizontal = HORIZONTAL_PADDING),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_google_logo),
            contentDescription = null,
            modifier = Modifier.size(LOGO_SIZE),
        )
        Spacer(Modifier.width(LOGO_TEXT_GAP))
        Text(
            text = stringResource(R.string.login_google_sign_in),
            style = UntangleTheme.typography.subtitle2,
            color = GOOGLE_BUTTON_LABEL,
        )
    }
}

private val GOOGLE_BUTTON_SURFACE = Color(0xFFFFFFFF)
private val GOOGLE_BUTTON_BORDER = Color(0xFF747775)
private val GOOGLE_BUTTON_LABEL = Color(0xFF1F1F1F)

private val BUTTON_HEIGHT = 48.dp
private val LOGO_SIZE = 20.dp
private val LOGO_TEXT_GAP = 10.dp
private val HORIZONTAL_PADDING = 12.dp
private const val DISABLED_ALPHA = 0.38f

@Preview(showBackground = true)
@Composable
private fun GoogleSignInButtonPreview() {
    UntangleTheme {
        GoogleSignInButton(onClick = {}, modifier = Modifier.padding(20.dp))
    }
}

@Preview(showBackground = true)
@Composable
private fun GoogleSignInButtonDisabledPreview() {
    UntangleTheme {
        GoogleSignInButton(onClick = {}, modifier = Modifier.padding(20.dp), enabled = false)
    }
}
