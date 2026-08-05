package com.untangle.feature.login.domain.model

/**
 * [displayName]이 없으면 제안은 **해제**된다 — 직전 계정 이름이 남으면 다른 사람 이름이 프리필된다.
 *
 * provider 사용자 id는 담지 않는다(iOS 형상 편차) — iOS는 Apple이 이름을 최초 승인 1회만 주기에
 * 이름 기억 사전의 키로 쓰지만, Android는 Credential Manager가 매 로그인 이름을 준다.
 */
internal data class ProviderCredential(
    val idToken: String,
    val displayName: String?,
)
