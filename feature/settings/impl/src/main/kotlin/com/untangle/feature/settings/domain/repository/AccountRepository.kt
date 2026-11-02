package com.untangle.feature.settings.domain.repository

internal interface AccountRepository {

    /**
     * 서버 삭제가 성공했을 때만 기기 흔적을 지운다(세션 clear 뒤 app이 Login으로 이동한다).
     * 실패는 그대로 던진다 — 서버 삭제 전 실패면 로컬 무변경이고 계정은 서버에 그대로 남아 있다.
     */
    suspend fun deleteAccount()
}
