package com.untangle.sync.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.sync.data.local.SyncPreferencesDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal interface SyncCacheModule {

    @Binds
    @IntoSet
    fun bindSyncPreferencesCleaner(impl: SyncPreferencesDataSource): CacheCleaner
}
