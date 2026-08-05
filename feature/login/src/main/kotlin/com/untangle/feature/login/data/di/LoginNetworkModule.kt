package com.untangle.feature.login.data.di

import com.untangle.core.network.TokenProvider
import com.untangle.core.network.TokenRefresher
import com.untangle.feature.login.data.repository.LoginRepositoryImpl
import com.untangle.feature.login.data.repository.SessionManager
import com.untangle.feature.login.data.repository.SessionTokenProvider
import com.untangle.feature.login.domain.repository.LoginRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** core:network엔 [TokenProvider]/[TokenRefresher] 기본 바인딩이 없다 — 이 피처가 실 seam을 제공한다. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class LoginNetworkModule {

    @Binds
    @Singleton
    abstract fun tokenProvider(impl: SessionTokenProvider): TokenProvider

    @Binds
    @Singleton
    abstract fun tokenRefresher(impl: SessionManager): TokenRefresher

    @Binds
    abstract fun authRepository(impl: LoginRepositoryImpl): LoginRepository
}
