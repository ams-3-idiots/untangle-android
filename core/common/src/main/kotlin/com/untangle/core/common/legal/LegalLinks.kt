package com.untangle.core.common.legal

/**
 * 앱 밖 문서 링크(이용약관·개인정보 처리방침·문의 채널)의 단일 출처. 소비 표면·소유 근거의
 * 정본: core/common/CLAUDE.md.
 *
 * 값은 양 플랫폼 공용(iOS `Common/Legal/LegalLinks.swift`)이고 스토어 콘솔(Play "개인정보처리방침" /
 * ASC "Privacy Policy URL")에도 같은 URL이 들어간다 — 교체 시 **두 저장소 + 두 콘솔을 함께** 맞춰야
 * 한다. 앱만 고치면 심사자가 보는 주소는 옛 문서로 남는다.
 *
 * Notion엔 내용이 같은 사본이 두 벌 있다 — 정본은 **`3a6d…` 사본**(사용자 확정). 남은 `3a5d…` 사본을
 * 다시 끌어오지 마라 — 내용이 같아 보여도 문서를 고치는 순간 갈린다.
 *
 * 워크스페이스 링크(`app.notion.com/p/...`)가 아니라 **공개 사이트 도메인**(`*.notion.site`)을 쓴다 —
 * 전자는 비로그인 방문자를 리다이렉트시키는 앱 셸이라, 세션 없이 URL을 여는 심사자·정책 크롤러에게
 * 불필요한 왕복을 준다.
 */
object LegalLinks {
    /** 서비스 이용약관. */
    const val TERMS_OF_SERVICE_URL = "https://gb6105.notion.site/3a6d3a514461808b9a47efb8fb260e8f"

    /** 개인정보 처리방침. */
    const val PRIVACY_POLICY_URL = "https://gb6105.notion.site/3a6d3a51446180f1b13fc3fe9aaaecb8"

    /** 문의 채널 — 카카오톡 오픈채팅. 인앱 피드백 폼과 별개(그쪽은 단방향 제출이라 대화가 안 된다). */
    const val CONTACT_URL = "https://open.kakao.com/o/sgF3hZyi"
}
