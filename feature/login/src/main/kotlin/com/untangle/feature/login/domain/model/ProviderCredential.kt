package com.untangle.feature.login.domain.model

/**
 * 로그인 provider가 한 번의 인증으로 준 것 — 서버 교환용 [idToken]과, 온보딩 이름 스텝에
 * 프리필할 [displayName]. 이름은 provider가 주지 않을 수 있어 nullable이고, 그때는 제안이
 * **해제**된다(직전 계정 이름이 남으면 다른 사람 이름이 프리필된다).
 *
 * provider 사용자 id는 담지 않는다 — iOS는 재로그인 대비 이름 기억 사전의 키로 쓰지만(Apple이
 * 이름을 최초 승인 1회만 준다) Android는 Credential Manager가 매 로그인 이름을 주므로 그 계층을
 * 이식하지 않았다(#208 D1).
 */
internal data class ProviderCredential(
    val idToken: String,
    val displayName: String?,
)
