package com.untangle.core.auth

import com.untangle.core.network.authenticator.TokenRefresher
import javax.inject.Inject

/**
 * [TokenManager]가 이 인터페이스를 직접 구현하지 않는 이유는 계층이다 — `TokenRefresher`는
 * core:network의 seam이고, public 타입의 상위 타입으로 얹으면 `TokenManager`를 컴파일하는 모든
 * 소비자(컴포지션 루트 포함)의 클래스패스에 core:network가 올라와야 한다.
 *
 * 위임만 하는 `TokenProvider` 어댑터를 없앤 것과 어긋나 보이지만 목적이 다르다: 그쪽은 캐시가
 * 이미 갖고 있던 같은 메서드를 한 번 더 감싼 것이었고, 이쪽은 전송 계층 타입을 공개 표면에서
 * 떼어내는 것이 존재 이유다.
 */
internal class AuthTokenRefresher @Inject constructor(
    private val tokenManager: TokenManager,
) : TokenRefresher {

    override fun refresh(staleAccessToken: String?): String? =
        tokenManager.refreshBlocking(staleAccessToken)
}
