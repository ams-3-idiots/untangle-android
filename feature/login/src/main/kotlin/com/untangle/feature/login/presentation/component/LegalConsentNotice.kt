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
 * 로그인 CTA 아래에 상시 노출되는 법적 고지 — 로그인을 진행하면 **만 14세 이상임을 확인**하고
 * 약관·개인정보 처리방침에 동의한 것으로 간주된다는 안내와, 두 문서로 가는 링크.
 *
 * 연령 문구가 있는 이유: 이용약관·개인정보 처리방침이 **만 14세 이상**으로 이용을 제한한다(개인정보 보호법
 * 제22조의2 — 만 14세 미만 아동의 개인정보를 처리하려면 법정대리인 동의와 그 확인 절차가 필요해, 그 장치를
 * 두지 않는 대신 하한을 긋는다). 그런데 앱 안에는 그 사실을 알리는 표면이 하나도 없었다. 스토어 연령 등급은
 * 13+(콘텐츠 적합성 기준)이라 약관 하한과 1년 차이가 나는데, 그 간극을 메우는 것이 이 문구다.
 *
 * 이건 **자기 확인(attestation)이지 연령 확인 메커니즘이 아니다** — 생년월일 입력이나 Declared Age Range
 * API 같은 검증 수단이 아니므로, 스토어 연령 등급 설문의 "나이 확인" 항목은 계속 '아니요'다.
 *
 * 링크는 Compose의 [LinkAnnotation.Url]로 표현한다 — 클릭 처리를 플랫폼 `UriHandler`가 맡으므로 화면이
 * `Intent`를 알 필요가 없고(피처는 브라우저 실행 책임을 지지 않음), 접근성 서비스에도 링크로 노출된다.
 *
 * 링크는 색만으로 구분하지 않고 **밑줄**을 함께 준다(색각 이상 사용자도 구분 가능 — WCAG 1.4.1).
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

// URL 값과 그 선택 근거(Notion 공개 도메인·스토어 콘솔 동기화)는 core:common `LegalLinks`가 소유한다
// (#170 승격 — 설정 화면이 같은 문서를 가리키는 두 번째 소비처가 됐다).

@Preview(showBackground = true)
@Composable
private fun LegalConsentNoticePreview() {
    UntangleTheme {
        LegalConsentNotice(modifier = Modifier.padding(20.dp))
    }
}
