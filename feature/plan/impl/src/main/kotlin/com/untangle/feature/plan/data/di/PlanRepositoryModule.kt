package com.untangle.feature.plan.data.di

import com.untangle.feature.plan.data.repository.PlanRepositoryImpl
import com.untangle.feature.plan.domain.repository.PlanRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlanRepositoryModule {

    @Binds
    abstract fun bindPlanRepository(impl: PlanRepositoryImpl): PlanRepository
}
