package com.untangle.core.analytics.replay.api

import kotlinx.coroutines.flow.Flow

/**
 * 사용자가 설정에서 끌 수 있는 **화면 이용 기록 수집 여부**([SessionRecorder]의 게이트).
 * 이름은 개인정보 처리방침 §2-가의 항목명과 같은 말이어야 한다 — 이 스위치가 끄는 것은
 * 세션 리플레이 하나뿐이고 GA4·Crashlytics·Performance는 대상이 아니다.
 *
 * **기본 바인딩이 없다** — 이 모듈은 저장소를 모르고, 실제 구현은 prefs를 소유한
 * `feature:settings`가 제공한다(core:network `TokenProvider`/`TokenRefresher`가 실 바인딩을
 * `feature:login`에서 받는 것과 같은 형상). 그래서 이 seam이 있어도 core:analytics는 여전히
 * 프로젝트 의존 0인 leaf다.
 */
interface SessionRecordingPreference {
    /** 수집 허용 여부. 미저장 상태의 기본값은 `true`(옵트아웃 모델). */
    val enabled: Flow<Boolean>
}
