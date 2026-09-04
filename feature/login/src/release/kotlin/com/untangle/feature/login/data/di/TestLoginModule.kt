package com.untangle.feature.login.data.di

import com.untangle.core.auth.AuthTokens
import com.untangle.feature.login.data.repository.TestLogin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 바인딩이 `src/main`이 아니라 빌드 타입 소스셋에 있는 이유 — 테스트 로그인 클래스와 `TEST_KEY`가
 * 스토어 아티팩트(prodRelease)에 실리지 않게 하기 위해서다.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object TestLoginModule {

    @Provides
    @Singleton
    fun providesTestLogin(): TestLogin = object : TestLogin {
        override val isAvailable: Boolean = false
        override suspend fun attempt(): AuthTokens? = null
    }
}
