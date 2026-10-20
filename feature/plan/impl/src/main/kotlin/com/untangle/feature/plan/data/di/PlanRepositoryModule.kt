package com.untangle.feature.plan.data.di

import com.untangle.feature.plan.data.repository.PlanRepositoryImpl
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.core.datastore.AccountScopedStore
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
    @IntoSet
    abstract fun bindAccountScopedStore(impl: PlanPreferencesDataSource): AccountScopedStore
}
