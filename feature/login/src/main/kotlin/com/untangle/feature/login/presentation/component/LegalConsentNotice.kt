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
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * 로그인 CTA 아래에 상시 노출되는 법적 고지 — 로그인을 진행하면 약관·개인정보 처리방침에 동의한 것으로
 * 간주된다는 안내와, 두 문서로 가는 링크.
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
            append("진행함으로써 ")
            withLink(LinkAnnotation.Url(TERMS_OF_SERVICE_URL, linkStyles)) {
                append("서비스 이용약관")
            }
            append(" 및 ")
            withLink(LinkAnnotation.Url(PRIVACY_POLICY_URL, linkStyles)) {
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

// TODO(#113): 실제 문서 URL로 교체 — 스토어 등록에도 동일 URL이 필요하다
//  (Play Console "개인정보처리방침" 필드 / App Store Connect "Privacy Policy URL").
private const val TERMS_OF_SERVICE_URL = "https://untangle.example.com/terms"
private const val PRIVACY_POLICY_URL = "https://untangle.example.com/privacy"

@Preview(showBackground = true)
@Composable
private fun LegalConsentNoticePreview() {
    UntangleTheme {
        LegalConsentNotice(modifier = Modifier.padding(20.dp))
    }
}
