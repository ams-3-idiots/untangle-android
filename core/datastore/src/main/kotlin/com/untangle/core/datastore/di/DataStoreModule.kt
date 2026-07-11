package com.untangle.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the single Preference [DataStore] backing the shared session/auth prefs.
 *
 * The datasources ([com.untangle.core.datastore.session.SessionPreferencesDataSource])
 * are the public surface; this module and the underlying [DataStore] instance stay
 * internal. One file (`untangle_session`) is dedicated to session material — a
 * later logout `clear-all` seam can wipe it wholesale (contract §3-A).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {

    @Provides
    @Singleton
    fun providesSessionDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile("untangle_session")
    }
}
