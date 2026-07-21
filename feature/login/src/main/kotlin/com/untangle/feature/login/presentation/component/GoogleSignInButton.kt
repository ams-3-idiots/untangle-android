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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.component.pressScaleClickable
import com.untangle.core.designsystem.theme.UntangleDimens
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R

/**
 * "Google 계정으로 로그인" CTA — **Google Identity 브랜딩 가이드라인**의 권장 형태를 따르는
 * 로그인 전용 버튼(계약 §4-C: 한 화면 전용 컴포저블은 피처 `presentation/component/`에 `internal`).
 *
 * ### 토큰 규칙의 의도적 예외
 * 이 버튼의 색·로고는 **Untangle 브랜드가 아니라 Google 상표**다. 가이드라인이 흰 배경 /
 * `#747775` 1dp 보더 / `#1F1F1F` 라벨 / 비변형 4색 G 로고를 규정하므로, 디자인 토큰으로
 * 치환하면 안 된다(디자이너가 primary 램프를 바꿔도 이 버튼은 **따라 변하면 안 됨**).
 * 그래서 `compose-component` §3의 "raw Color 금지"에 대한 **문서화된 예외**로 아래 상수를 둔다 —
 * 다른 컴포넌트에 복사하지 말 것.
 *
 * ### 가이드라인 준수 항목
 * - 로고: `ic_google_logo`(4색 비변형), 20dp — 틴트·리컬러 금지
 * - 라벨: 승인된 한국어 문구 "Google 계정으로 로그인"
 * - 높이 48dp(가이드라인 최소 40dp + Android 터치 타깃 48dp), pill 라운드(가이드라인이 허용하는
 *   rounded 변형 — 앱의 pill 언어와도 일치)
 * - 모션은 앱 관례대로 press-shrink(`pressScaleClickable`) — ripple 금지
 *
 * @param onClick 탭 시 Credential Manager 플로우 시작.
 * @param enabled `false`면 입력 차단 + 뮤트(로그인 진행 중).
 */
@Composable
internal fun GoogleSignInButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(BUTTON_HEIGHT)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(UntangleTheme.shapes.pill)
            .background(GOOGLE_BUTTON_SURFACE)
            .border(BorderStroke(1.dp, GOOGLE_BUTTON_BORDER), UntangleTheme.shapes.pill)
            .pressScaleClickable(
                onClick = onClick,
                pressedScale = UntangleDimens.PRESS_SCALE_CONTROL,
                enabled = enabled,
                role = Role.Button,
            )
            .padding(horizontal = HORIZONTAL_PADDING),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_google_logo),
            // 로고 자체가 브랜드 표식이라 별도 설명 불필요 — 라벨 텍스트가 버튼 의미를 전달한다.
            contentDescription = null,
            modifier = Modifier.size(LOGO_SIZE),
        )
        Spacer(Modifier.width(LOGO_TEXT_GAP))
        Text(
            text = "Google 계정으로 로그인",
            // 가이드라인은 Roboto Medium 14sp를 권장 — 앱은 Pretendard 단일 폰트 스택이라
            // 가장 근접한 슬롯(subtitle2 = 14sp/600)으로 대체한다(폰트 외 규격은 전부 준수).
            style = UntangleTheme.typography.subtitle2,
            color = GOOGLE_BUTTON_LABEL,
        )
    }
}

/** 가이드라인 규정 색 — Untangle 토큰 아님(위 KDoc "의도적 예외" 참조). */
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
