package com.untangle.feature.login.presentation.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.untangle.core.common.legal.LegalLinks
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.feature.login.R

/**
 * 로그인 진행 = 만 14세 이상 자기 확인 + 약관·처리방침 동의 간주 고지 + 두 문서 링크.
 * 연령 문구는 약관의 만 14세 하한(개인정보 보호법 제22조의2)을 앱 안에서 알리는 유일한 표면이며,
 * **자기 확인(attestation)이지 연령 검증 수단이 아니다** — 스토어 등급 설문의 "나이 확인"은 계속 '아니요'.
 * 링크는 [LinkAnnotation.Url] — 클릭은 플랫폼 `UriHandler` 몫이라 피처가 `Intent`를 모르고,
 * 접근성 서비스에도 링크로 노출된다. 색만으로 구분하지 않고 **밑줄** 동반(색각 이상 사용자 구분 — WCAG 1.4.1).
 *
 * 문장은 한 리소스에 두고 링크 라벨만 인자로 끼운다 — 조각으로 쪼개면 어순이 한국어에 묶인다.
 * 링크 구간은 치환된 문장에서 라벨을 되찾아 붙이므로 번역이 인자 순서를 바꿔도 성립한다.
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

    val termsLabel = stringResource(R.string.login_legal_terms)
    val privacyLabel = stringResource(R.string.login_legal_privacy)
    val sentence = stringResource(R.string.login_legal_consent, termsLabel, privacyLabel)

    Text(
        text = buildAnnotatedString {
            append(sentence)
            addLegalLink(sentence, termsLabel, LegalLinks.TERMS_OF_SERVICE_URL, linkStyles)
            addLegalLink(sentence, privacyLabel, LegalLinks.PRIVACY_POLICY_URL, linkStyles)
        },
        style = UntangleTheme.typography.caption1,
        color = colors.label.assistive,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

private fun AnnotatedString.Builder.addLegalLink(
    sentence: String,
    label: String,
    url: String,
    styles: TextLinkStyles,
) {
    val range = legalLinkRange(sentence, label) ?: return
    addLink(LinkAnnotation.Url(url, styles), range.first, range.last + 1)
}

/**
 * 치환된 문장에서 링크 라벨이 차지하는 구간(끝 포함). 못 찾으면 null이고 호출부는 그 링크만
 * 건너뛴다 — 문구가 개정돼 라벨이 어긋나도 **고지 자체는 떠야 한다**(링크 없는 고지 > 크래시).
 */
internal fun legalLinkRange(sentence: String, label: String): IntRange? {
    if (label.isEmpty()) return null
    val start = sentence.indexOf(label)
    return if (start < 0) null else start until start + label.length
}

// URL 값과 정본 사본 선택 근거(Notion 공개 도메인·스토어 콘솔 동기화)는 core:common `LegalLinks` 소유.

@Preview(showBackground = true)
@Composable
private fun LegalConsentNoticePreview() {
    UntangleTheme {
        LegalConsentNotice(modifier = Modifier.padding(20.dp))
    }
}
