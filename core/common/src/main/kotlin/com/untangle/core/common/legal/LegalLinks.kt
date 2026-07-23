package com.untangle.core.common.legal

/**
 * 앱 밖 문서로 나가는 링크 — 이용약관·개인정보 처리방침·문의 채널.
 *
 * **왜 core:common인가.** 소비 표면이 둘이 됐다(#170) — 로그인 게이트의 동의 고지와 설정 화면의
 * 문서 행. 두 벌로 두면 한쪽만 교체됐을 때 같은 앱이 화면마다 다른 문서를 가리키게 되고, 그건 링크가
 * 깨진 것보다 알아채기 어렵다. core:common은 이미 전 모듈이 의존하는 compose-free leaf라 이 값을
 * 여기 두는 데 새 의존이 필요 없다.
 *
 * **값은 양 플랫폼 공용이다.** iOS도 같은 문서를 가리키고(`Common/Legal/LegalLinks.swift`), 스토어
 * 콘솔에도 같은 URL을 등록한다(Play Console "개인정보처리방침" 필드 / App Store Connect "Privacy
 * Policy URL"). 따라서 URL을 교체할 때는 **두 저장소 + 두 콘솔을 함께** 맞춰야 한다 — 앱만 고치면
 * 심사자가 보는 주소는 옛 문서로 남는다.
 *
 * **어느 사본이 정본인지는 이미 정해졌다.** Notion에 내용이 같은 사본이 두 벌 있었고(#170 조사 —
 * 본문 대조 결과 제목 띄어쓰기 외 동일) Android와 iOS가 서로 다른 쪽을 가리키고 있었다. 사용자 결정으로
 * **`3a6d…` 사본**(iOS가 쓰던 쪽, 데이터베이스 안의 페이지)을 정본으로 확정하고 Android를 여기 맞췄다.
 * 남은 `3a5d…` 사본을 다시 끌어오지 마라 — 내용이 같아 보여도 문서를 고치는 순간 갈린다.
 *
 * 문서는 Notion에 작성·게시돼 있다(웹에 게시 = 로그인 없이 열람 가능). 워크스페이스 링크
 * (`app.notion.com/p/...`)가 아니라 **공개 사이트 도메인**(`*.notion.site`)을 쓴다 — 전자는 비로그인
 * 방문자를 공개 뷰로 리다이렉트시키는 앱 셸이라, 세션 없이 URL을 여는 심사자·정책 크롤러에게 불필요한
 * 왕복(경우에 따라 로그인 화면)을 준다. 후자가 공개 공유의 정본 주소다.
 */
object LegalLinks {
    /** 서비스 이용약관. */
    const val TERMS_OF_SERVICE_URL = "https://gb6105.notion.site/3a6d3a514461808b9a47efb8fb260e8f"

    /** 개인정보 처리방침. */
    const val PRIVACY_POLICY_URL = "https://gb6105.notion.site/3a6d3a51446180f1b13fc3fe9aaaecb8"

    /**
     * 문의 채널 — 카카오톡 오픈채팅. 앱 안에서 답을 주지 못하는 문의(계정·결제·버그 재현 등)를
     * 사람에게 넘기는 창구다(설정 화면의 인앱 피드백 폼과 별개 — 그쪽은 단방향 제출이라 대화가 안 된다).
     */
    const val CONTACT_URL = "https://open.kakao.com/o/sgF3hZyi"
}
