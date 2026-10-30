package com.untangle.core.auth

/**
 * `DELETE me` 직전, 세션이 유효할 때 세션 mutex 밖에서 도는 서버 쪽 정리. 인증된 요청을 보내도 된다.
 * 실패는 구현이 기록하고 삼킨다(실행부는 결과를 버린다). 로컬 저장소는 지우지 않는다 — 서버 삭제가
 * 실패하면 같은 값으로 다시 등록해야 하고, 로컬은 세션 폐기 뒤 [com.untangle.core.cache.CacheCleaner]가 지운다.
 */
fun interface AccountDeletionPreparer {
    suspend fun prepare(accountId: String)
}
