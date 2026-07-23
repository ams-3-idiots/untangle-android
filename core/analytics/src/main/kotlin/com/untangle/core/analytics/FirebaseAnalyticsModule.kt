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
 * Provides the [FirebaseAnalytics] singleton. Kept in src/main so both variants share the
 * definition; the provider is lazy, so under debug — where nothing injects
 * [FirebaseAnalytics] — it is never actually invoked.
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
