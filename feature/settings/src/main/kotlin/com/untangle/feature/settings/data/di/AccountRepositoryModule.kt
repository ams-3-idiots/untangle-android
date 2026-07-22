package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.repository.AccountRepositoryImpl
import com.untangle.feature.settings.domain.repository.AccountRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binds the [AccountRepositoryImpl] (data) to the [AccountRepository] (domain) contract. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AccountRepositoryModule {

    @Binds
    abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository
}
