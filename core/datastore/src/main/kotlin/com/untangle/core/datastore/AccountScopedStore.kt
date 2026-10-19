package com.untangle.core.datastore

/**
 * 계정 수명 키를 가진 피처 파일. 피처가 `@IntoSet`으로 등록하고, 앱 초기화가 등록된 파일을 모두 비운다 —
 * 초기화하는 쪽이 키를 가진 피처를 몰라도 된다.
 */
interface AccountScopedStore {
    suspend fun clear()
}
