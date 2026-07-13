package com.untangle.core.analytics

import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the [FirebaseCrashlytics] singleton. Kept in src/main (not src/release)
 * so both build variants share the same provider definition; the provider is
 * lazy, so in the debug variant — where the bound reporter is [StubCrashReporter]
 * and nothing injects [FirebaseCrashlytics] — this is never actually invoked.
 *
 * Unlike [FirebaseAnalytics], `FirebaseCrashlytics.getInstance()` takes no Context.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object FirebaseCrashlyticsModule {
    @Provides
    @Singleton
    fun provideFirebaseCrashlytics(): FirebaseCrashlytics = FirebaseCrashlytics.getInstance()
}
