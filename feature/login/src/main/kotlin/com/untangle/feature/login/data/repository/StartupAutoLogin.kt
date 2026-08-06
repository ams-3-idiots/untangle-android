package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * debug 전용 콜드스타트 우회 seam(release 바인딩은 null). [SessionManager]가 저장된 세션이 비었을 때
 * 프로세스당 1회, 게이트를 로그인 화면으로 넘기기 **전에** 조회한다. 토큰을 저장하지 않고
 * **반환**한다 — [SessionManager]가 토큰 변이의 유일한 지점으로 남는다.
 */
internal fun interface StartupAutoLogin {

    suspend fun attempt(): TokenResponseDto?
}
