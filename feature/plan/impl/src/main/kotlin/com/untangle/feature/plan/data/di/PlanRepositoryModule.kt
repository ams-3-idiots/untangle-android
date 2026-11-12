package com.untangle.feature.plan.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.feature.plan.data.repository.PlanCalendarRepositoryImpl
import com.untangle.feature.plan.data.repository.PlanRepositoryImpl
import com.untangle.feature.plan.domain.repository.PlanCalendarRepository
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.data.local.PlanPreferencesDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlanRepositoryModule {

    @Binds
    abstract fun bindPlanRepository(impl: PlanRepositoryImpl): PlanRepository

    @Binds
    abstract fun bindPlanCalendarRepository(impl: PlanCalendarRepositoryImpl): PlanCalendarRepository

    @Binds
    @IntoSet
    abstract fun bindCacheCleaner(impl: PlanPreferencesDataSource): CacheCleaner
}
