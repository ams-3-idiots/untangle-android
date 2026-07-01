package com.untangle.core.analytics

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the [FirebaseAnalytics] singleton. Kept in src/main (not src/release)
 * so both build variants share the same provider definition; the provider is
 * lazy, so in the debug variant — where the bound helper is [StubAnalyticsHelper]
 * and nothing injects [FirebaseAnalytics] — this is never actually invoked.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object FirebaseAnalyticsModule {
    @Provides
    @Singleton
    fun provideFirebaseAnalytics(
        @ApplicationContext context: Context,
    ): FirebaseAnalytics = FirebaseAnalytics.getInstance(context)
}
