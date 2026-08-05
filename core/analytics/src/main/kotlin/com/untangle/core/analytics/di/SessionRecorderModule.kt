package com.untangle.core.analytics.di

import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.analytics.replay.impl.ClaritySessionRecorder
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * src/main에 두는 단일 바인딩 — `AnalyticsModule`·`CrashReporterModule`과 달리 build type별
 * 교체가 없다. 세션 리플레이는 양 variant에서 실제로 수집하고 `logLevel`만 갈리며, 그 분기는
 * [ClaritySessionRecorder] 안의 `BuildConfig.DEBUG`가 처리한다.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SessionRecorderModule {
    @Binds
    abstract fun bindSessionRecorder(impl: ClaritySessionRecorder): SessionRecorder
}
