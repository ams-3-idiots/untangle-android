package com.untangle.feature.settings.presentation

/**
 * 교체 시 `feature:login` `LegalLinks` · iOS `feature/Login`·`feature/Settings` `Presentation/LegalLinks.swift` · 스토어 콘솔 2곳(Play·ASC)을 함께 맞춘다.
 * Notion에 내용이 같은 사본이 두 벌 있으며 정본은 `3a6d…` — `3a5d…`를 다시 끌어오지 마라.
 * 워크스페이스 링크가 아니라 공개 도메인(`*.notion.site`)이어야 비로그인 방문자가 바로 열린다.
 */
internal object LegalLinks {
    const val TERMS_OF_SERVICE_URL = "https://gb6105.notion.site/3a6d3a514461808b9a47efb8fb260e8f"

    const val PRIVACY_POLICY_URL = "https://gb6105.notion.site/3a6d3a51446180f1b13fc3fe9aaaecb8"

    const val CONTACT_URL = "https://open.kakao.com/o/gd7DhZyi"

    // Play는 리뷰 작성 화면으로 바로 가는 링크가 없어 앱 상세로 간다(리뷰 작성 버튼이 그 화면에 있다).
    // dev flavor도 스토어의 prod 패키지로 간다.
    const val PLAY_STORE_REVIEW_URL = "https://play.google.com/store/apps/details?id=untangle.ai.kr"
}
