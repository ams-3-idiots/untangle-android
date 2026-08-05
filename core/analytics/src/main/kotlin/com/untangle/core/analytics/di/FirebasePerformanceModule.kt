package com.untangle.core.analytics.di

import com.google.firebase.perf.FirebasePerformance
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides the [FirebasePerformance] singleton. Kept in src/main so both variants share the
 * definition; the provider is lazy, so under debug — where nothing injects
 * [FirebasePerformance] — it is never actually invoked.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object FirebasePerformanceModule {
    @Provides
    @Singleton
    fun provideFirebasePerformance(): FirebasePerformance = FirebasePerformance.getInstance()
}
