package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.remote.dto.TokenResponseDto

/**
 * debug 전용 수동 로그인 seam. 자동 우회(`BuildConfig.AUTH_BYPASS`)와 **의도적으로 독립**이다 —
 * 버튼 자체가 opt-in이라 콜드스타트는 실 Google 플로우로 둘 수 있다. 토큰을 저장하지 않고
 * **반환**한다 — [SessionManager]가 토큰 변이의 유일한 지점으로 남는다.
 */
internal interface DevLogin {

    /** release에서는 항상 `false`. */
    val isAvailable: Boolean

    /** `null` = 사용 불가·실패. 취소만 전파한다. */
    suspend fun attempt(): TokenResponseDto?
}
