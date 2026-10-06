package com.untangle.feature.login.presentation.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R
import com.untangle.feature.login.presentation.LegalLinks

/**
 * 연령 문구는 약관의 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 유일한 표면이며,
 * **자기 확인(attestation)이지 연령 검증 수단이 아니다** — 스토어 등급 설문의 "나이 확인"은 계속 '아니요'.
 * 밑줄은 색만으로 링크를 구분하지 않기 위한 것(WCAG 1.4.1).
 *
 * 문장은 한 리소스에 두고 링크 라벨만 인자로 끼운다 — 조각으로 쪼개면 어순이 한국어에 묶인다.
 */
@Composable
internal fun LegalConsentNotice(
    onTermsClick: () -> Unit,
    onPrivacyClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val colors = UntangleTheme.colors
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = colors.label.neutral,
            textDecoration = TextDecoration.Underline,
        ),
    )

    val termsLabel = stringResource(R.string.login_legal_terms)
    val privacyLabel = stringResource(R.string.login_legal_privacy)
    val sentence = stringResource(R.string.login_legal_consent, termsLabel, privacyLabel)

    Text(
        text = legalConsentText(
            sentence = sentence,
            termsLabel = termsLabel,
            privacyLabel = privacyLabel,
            styles = linkStyles,
            onTermsClick = onTermsClick,
            onPrivacyClick = onPrivacyClick,
            openUri = uriHandler::openUri,
        ),
        // 가장 작은 토큰(caption1 12sp)보다 낮춰 CTA보다 눈에 덜 띄게 한다.
        style = UntangleTheme.typography.caption1.copy(fontSize = 10.sp, lineHeight = 14.sp),
        color = colors.label.assistive,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

internal fun legalConsentText(
    sentence: String,
    termsLabel: String,
    privacyLabel: String,
    styles: TextLinkStyles,
    onTermsClick: () -> Unit,
    onPrivacyClick: () -> Unit,
    openUri: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    append(sentence)
    addLegalLink(sentence, termsLabel, LegalLinks.TERMS_OF_SERVICE_URL, styles, onTermsClick, openUri)
    addLegalLink(sentence, privacyLabel, LegalLinks.PRIVACY_POLICY_URL, styles, onPrivacyClick, openUri)
}

private fun AnnotatedString.Builder.addLegalLink(
    sentence: String,
    label: String,
    url: String,
    styles: TextLinkStyles,
    onClick: () -> Unit,
    openUri: (String) -> Unit,
) {
    val range = legalLinkRange(sentence, label) ?: return
    addLink(
        LinkAnnotation.Url(url, styles) {
            onClick()
            try {
                openUri(url)
            } catch (_: IllegalArgumentException) {
                // Compose의 기본 URL 링크와 같이 처리할 앱이 없으면 클릭을 무시한다.
            }
        },
        range.first,
        range.last + 1,
    )
}

internal fun legalLinkRange(sentence: String, label: String): IntRange? {
    if (label.isEmpty()) return null
    val start = sentence.indexOf(label)
    return if (start < 0) null else start until start + label.length
}

@Preview(showBackground = true)
@Composable
private fun LegalConsentNoticePreview() {
    UntangleTheme {
        LegalConsentNotice(
            onTermsClick = {},
            onPrivacyClick = {},
            modifier = Modifier.padding(20.dp),
        )
    }
}
