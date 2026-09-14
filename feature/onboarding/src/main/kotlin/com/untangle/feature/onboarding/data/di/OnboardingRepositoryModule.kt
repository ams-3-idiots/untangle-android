package com.untangle.feature.onboarding.data.di

import com.untangle.feature.onboarding.data.repository.OnboardingRepositoryImpl
import com.untangle.feature.onboarding.data.repository.ReportRepositoryImpl
import com.untangle.feature.onboarding.domain.repository.OnboardingRepository
import com.untangle.feature.onboarding.domain.repository.ReportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class OnboardingRepositoryModule {

    @Binds
    abstract fun bindOnboardingRepository(impl: OnboardingRepositoryImpl): OnboardingRepository

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository
}
