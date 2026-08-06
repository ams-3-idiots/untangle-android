package com.untangle.feature.settings.data.di

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.feature.settings.data.repository.PrefsSessionRecordingPreference
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * core:analytics의 [SessionRecordingPreference]에 유일한 바인딩을 공급한다 — 그쪽엔 기본
 * 바인딩이 없으므로 이 모듈이 빠지면 앱 그래프가 컴파일되지 않는다(조용한 수집 재개가 아니라
 * 빌드 실패로 드러나는 편이 안전하다).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SessionRecordingModule {

    @Binds
    abstract fun bindSessionRecordingPreference(
        impl: PrefsSessionRecordingPreference,
    ): SessionRecordingPreference
}
