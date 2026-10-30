package com.untangle.app.di

import com.untangle.core.common.coroutines.ApplicationScope
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ApplicationModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun providesApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // 스코프를 붙이지 않는다 — 주입받는 시점의 기기 시간대를 읽어, 이전에 각 클래스가 생성자에서 만들던 것과 같다.
    @Provides
    fun providesClock(): Clock = Clock.systemDefaultZone()
}
