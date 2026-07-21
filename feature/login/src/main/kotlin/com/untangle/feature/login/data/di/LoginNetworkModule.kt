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

/**
 * Binds the auth slice's implementations to their interfaces. Two of these are the **real
 * core:network seam bindings** the shared OkHttp stack needs (core:network binds no default):
 * [TokenProvider] (reads the current access token) and [TokenRefresher] (single-flight 401
 * refresh). Plus the feature's own [LoginRepository]. Feature Hilt `@Module`s live in `data/di/`.
 */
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
