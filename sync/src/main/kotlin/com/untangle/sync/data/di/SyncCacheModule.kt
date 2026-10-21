package com.untangle.sync.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.sync.data.local.SyncPreferencesDataSource
import dagger.Provides
import com.untangle.core.datastore.PreferencesStoreFactory
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal object SyncCacheModule {

    @Provides
    @IntoSet
    fun provideSyncPreferencesCleaner(
        impl: SyncPreferencesDataSource,
        factory: PreferencesStoreFactory,
    ): CacheCleaner = factory.recoverableCleaner(SyncPreferencesDataSource.FILE, impl)
}
