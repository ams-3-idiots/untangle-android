package com.untangle.feature.login.presentation.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.common.legal.LegalLinks
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * 로그인 진행 = 만 14세 이상 자기 확인 + 약관·처리방침 동의 간주 고지 + 두 문서 링크.
 * 연령 문구는 약관의 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 유일한 표면이며,
 * **자기 확인(attestation)이지 연령 검증 수단이 아니다** — 스토어 등급 설문의 "나이 확인"은 계속 '아니요'.
 * 링크는 [LinkAnnotation.Url] — 클릭은 플랫폼 `UriHandler` 몫이라 피처가 `Intent`를 모르고,
 * 접근성 서비스에도 링크로 노출된다. 색만으로 구분하지 않고 **밑줄** 동반(색각 이상 사용자 구분 — WCAG 1.4.1).
 */
@Composable
internal fun LegalConsentNotice(
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = colors.label.neutral,
            textDecoration = TextDecoration.Underline,
        ),
    )

    Text(
        text = buildAnnotatedString {
            append("진행함으로써 만 14세 이상임을 확인하고, ")
            withLink(LinkAnnotation.Url(LegalLinks.TERMS_OF_SERVICE_URL, linkStyles)) {
                append("서비스 이용약관")
            }
            append(" 및 ")
            withLink(LinkAnnotation.Url(LegalLinks.PRIVACY_POLICY_URL, linkStyles)) {
                append("개인정보 처리방침")
            }
            append("에 동의하게 됩니다.")
        },
        style = UntangleTheme.typography.caption1,
        color = colors.label.assistive,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

// URL 값과 정본 사본 선택 근거(Notion 공개 도메인·스토어 콘솔 동기화)는 core:common `LegalLinks` 소유.

@Preview(showBackground = true)
@Composable
private fun LegalConsentNoticePreview() {
    UntangleTheme {
        LegalConsentNotice(modifier = Modifier.padding(20.dp))
    }
}
