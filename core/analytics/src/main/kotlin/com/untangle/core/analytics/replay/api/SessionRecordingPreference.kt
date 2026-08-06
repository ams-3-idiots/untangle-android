package com.untangle.core.analytics.replay.api

import kotlinx.coroutines.flow.Flow

/**
 * 이름은 개인정보 처리방침 §2-가의 항목명과 같은 말이어야 한다 — 이 스위치가 끄는 것은 세션
 * 리플레이 하나뿐이고 GA4·Crashlytics·Performance는 대상이 아니다.
 *
 * 기본 바인딩이 없다 — 실 구현은 prefs를 소유한 `feature:settings`가 제공한다.
 */
interface SessionRecordingPreference {
    /** 미저장 상태의 기본값은 `true`(옵트아웃 모델). */
    val enabled: Flow<Boolean>
}
