package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.repository.DevLogin
import com.untangle.feature.login.data.repository.StartupAutoLogin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 바인딩이 `src/main`이 아니라 build-type 소스셋에 있는 이유 — debug 단축 경로 클래스와 `TEST_KEY`가
 * release 아티팩트에 아예 실리지 않게 하기 위해서다.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object StartupAutoLoginModule {

    @Provides
    @Singleton
    fun providesStartupAutoLogin(): StartupAutoLogin = StartupAutoLogin { null }

    @Provides
    @Singleton
    fun providesDevLogin(): DevLogin = object : DevLogin {
        override val isAvailable: Boolean = false
        override suspend fun attempt(): TokenResponseDto? = null
    }
}
