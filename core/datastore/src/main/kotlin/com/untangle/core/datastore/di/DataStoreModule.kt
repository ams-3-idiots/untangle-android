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
import javax.inject.Qualifier
import javax.inject.Singleton

/** Qualifies the [DataStore] backed by the `untangle_session` file (auth session material). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SessionDataStore

/** Qualifies the [DataStore] backed by the `untangle_user` file (user name/AI consent, #129). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UserDataStore

/**
 * Provides the Preference [DataStore] instances backing the shared prefs.
 *
 * The datasources ([com.untangle.core.datastore.session.SessionPreferencesDataSource],
 * [com.untangle.core.datastore.user.UserPreferencesDataSource]) are the public
 * surface; this module, the qualifiers and the underlying [DataStore] instances
 * stay internal. Each concern gets a dedicated file — `untangle_session` for
 * session material, `untangle_user` for user profile/consent prefs — so a later
 * logout `clear-all` seam can wipe them wholesale (contract §3-A).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {

    @Provides
    @Singleton
    @SessionDataStore
    fun providesSessionDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile("untangle_session")
    }

    @Provides
    @Singleton
    @UserDataStore
    fun providesUserDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile("untangle_user")
    }
}
