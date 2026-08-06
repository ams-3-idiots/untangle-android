package com.untangle.core.analytics.di

import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the [FirebaseCrashlytics] singleton. Kept in src/main so both variants share the
 * definition; the provider is lazy, so under debug — where nothing injects
 * [FirebaseCrashlytics] — it is never actually invoked.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object FirebaseCrashlyticsModule {
    @Provides
    @Singleton
    fun provideFirebaseCrashlytics(): FirebaseCrashlytics = FirebaseCrashlytics.getInstance()
}
