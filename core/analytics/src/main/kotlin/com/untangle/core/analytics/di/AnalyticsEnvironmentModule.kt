package com.untangle.core.analytics.di

import com.untangle.core.analytics.environment.api.AnalyticsEnvironment
import com.untangle.core.analytics.environment.impl.FirebaseAnalyticsEnvironment
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * src/main에 두는 단일 바인딩 — `AnalyticsModule`·`CrashReporterModule`과 달리 build type별 교체가
 * 없다. 양 variant가 같은 Firebase 백엔드로 보내고 갈리는 것은 seam이 **싣는 값**뿐이며, 그 값은
 * `:app`이 [AnalyticsEnvironment.start]로 넘긴다(`SessionRecorderModule`과 같은 경우).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsEnvironmentModule {
    @Binds
    abstract fun bindAnalyticsEnvironment(impl: FirebaseAnalyticsEnvironment): AnalyticsEnvironment
}
