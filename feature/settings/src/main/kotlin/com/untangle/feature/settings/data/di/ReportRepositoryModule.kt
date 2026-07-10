package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.repository.ReportRepositoryImpl
import com.untangle.feature.settings.domain.repository.ReportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binds the [ReportRepositoryImpl] (data) to the [ReportRepository] (domain) contract. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReportRepositoryModule {

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository
}
