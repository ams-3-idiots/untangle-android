package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.repository.AuthRepositoryImpl
import com.untangle.feature.login.data.repository.OnboardingRepositoryImpl
import com.untangle.feature.login.data.repository.SampleTaskRepositoryImpl
import com.untangle.feature.login.domain.repository.AuthRepository
import com.untangle.feature.login.domain.repository.OnboardingRepository
import com.untangle.feature.login.domain.repository.SampleTaskRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * `TokenProvider`/`TokenRefresher` 바인딩은 여기 없다 — 토큰 seam은 `:core:auth`가 채운다.
 * 이 모듈이 남기는 것은 로그인 플로우 계약 하나뿐이다.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class LoginRepositoryModule {

    @Binds
    abstract fun authRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    abstract fun sampleTaskRepository(impl: SampleTaskRepositoryImpl): SampleTaskRepository

    @Binds
    abstract fun onboardingRepository(impl: OnboardingRepositoryImpl): OnboardingRepository
}
