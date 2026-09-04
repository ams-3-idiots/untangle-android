package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.service.TestLoginService
import com.untangle.feature.login.data.repository.TestLogin
import com.untangle.feature.login.data.repository.TestLoginImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/** `src/prod` 미러가 no-op을 제공한다 — variant마다 이 seam의 구현이 정확히 하나다. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TestLoginModule {

    @Binds
    @Singleton
    abstract fun bindsTestLogin(impl: TestLoginImpl): TestLogin

    companion object {
        @Provides
        @Singleton
        fun providesTestLoginService(retrofit: Retrofit): TestLoginService =
            retrofit.create(TestLoginService::class.java)
    }
}
