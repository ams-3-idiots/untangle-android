package com.untangle.core.datastore.di

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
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

/** Qualifies the [DataStore] backed by the `untangle_user` file (user profile prefs). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UserDataStore

/**
 * Qualifies the [DataStore] backed by the `untangle_settings` file (device-scoped app settings).
 * Separate from `untangle_user` because these keys **outlive the account** — nothing clears them.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SettingsDataStore

/**
 * Provides the Preference [DataStore] instances backing the shared prefs. The datasources are
 * the public surface; this module, the qualifiers and the [DataStore] instances stay internal.
 * Each concern gets a dedicated file (`untangle_session` / `untangle_user` / `untangle_settings`)
 * so a lifetime boundary is a file boundary: logout wipes whole concerns at once and leaves the
 * settings file untouched.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {

    @Provides
    @Singleton
    @SessionDataStore
    fun providesSessionDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = replaceCorruptedStore(),
    ) {
        context.preferencesDataStoreFile("untangle_session")
    }

    @Provides
    @Singleton
    @UserDataStore
    fun providesUserDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = replaceCorruptedStore(),
    ) {
        context.preferencesDataStoreFile("untangle_user")
    }

    @Provides
    @Singleton
    @SettingsDataStore
    fun providesSettingsDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = replaceCorruptedStore(),
    ) {
        context.preferencesDataStoreFile("untangle_settings")
    }

    /**
     * Rewrites an unreadable prefs file as an empty store. Without a handler a
     * [CorruptionException] is thrown by **every** read and write for the life of the install —
     * there is no recovery path short of clearing app data. Emptying degrades in the direction
     * each datasource already treats as safe: logged out / re-onboard / default settings.
     */
    private fun replaceCorruptedStore() =
        ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }
}
