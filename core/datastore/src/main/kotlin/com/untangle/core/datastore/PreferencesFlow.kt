package com.untangle.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

/**
 * 읽기 실패를 **종결이 아니게** 만든다: [IOException]은 [emptyPreferences]로 강등되고(안전 기본값은
 * 각 호출부의 `map`이 결정) 수집이 재개돼 이후 쓰기가 여전히 관찰자에게 닿는다.
 *
 * `Flow.catch`는 금지 — 대체값을 흘린 뒤 flow를 **완료**시킨다. 한 번의 일시적 읽기 실패가 남은
 * 프로세스 동안 스토어를 잠가, 세션을 관찰하는 인증 게이트가 로그아웃 `clear()`를 영영 보지 못한다
 * (로그아웃이 아무 에러 없이 무음으로 실패한다).
 */
internal fun DataStore<Preferences>.dataOrEmpty(): Flow<Preferences> = data
    .retryWhen { throwable, _ ->
        if (throwable is IOException) {
            emit(emptyPreferences())
            delay(RETRY_DELAY_MS)
            true
        } else {
            false
        }
    }

private const val RETRY_DELAY_MS = 500L
