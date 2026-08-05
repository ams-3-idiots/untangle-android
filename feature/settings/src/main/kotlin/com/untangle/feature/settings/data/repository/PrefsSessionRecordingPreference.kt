package com.untangle.feature.settings.data.repository

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * core:analytics의 [SessionRecordingPreference] 실 바인딩 — 세션 리플레이 seam이 저장소를 모른
 * 채 사용자 선택을 읽게 하는 어댑터(core:network `TokenProvider`를 feature:login이 채우는 것과
 * 같은 형상). 이 방향 덕에 **`feature:settings`는 Clarity를 알지 못하고** core:analytics는
 * 프로젝트 의존 0인 leaf로 남는다.
 */
@Singleton
internal class PrefsSessionRecordingPreference @Inject constructor(
    private val preferences: SettingsPreferencesDataSource,
) : SessionRecordingPreference {

    override val enabled: Flow<Boolean> = preferences.sessionRecordingEnabled
}
