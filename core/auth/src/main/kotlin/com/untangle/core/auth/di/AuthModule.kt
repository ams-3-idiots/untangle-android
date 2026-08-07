package com.untangle.core.auth.di

import com.untangle.core.auth.AuthTokenRefresher
import com.untangle.core.auth.TokenMemoryCache
import com.untangle.core.auth.remote.AuthService
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.TokenRefresher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * core:network엔 [TokenProvider]/[TokenRefresher] 기본 바인딩이 없다 — 이 모듈이 실 seam을 제공한다.
 * 둘 다 `@Singleton` 구현을 가리키므로 요청에 붙는 토큰과 갱신이 같은 캐시를 본다.
 *
 * `StartupAuthBootstrap` 바인딩은 여기 없다 — 콜드스타트에 무엇을 시도할지는 로그인 쪽이 정한다
 * (buildType별로 갈리므로 `feature:login`이 제공).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AuthModule {

    @Binds
    @Singleton
    abstract fun tokenRefresher(impl: AuthTokenRefresher): TokenRefresher

    /** 캐시가 곧 provider다 — 매 요청 읽히는 스냅샷이라 위임 어댑터를 따로 두지 않는다. */
    @Binds
    @Singleton
    abstract fun tokenProvider(impl: TokenMemoryCache): TokenProvider
}

@Module
@InstallIn(SingletonComponent::class)
internal object AuthServiceModule {

    @Provides
    @Singleton
    fun providesAuthService(retrofit: Retrofit): AuthService = retrofit.create(AuthService::class.java)
}
