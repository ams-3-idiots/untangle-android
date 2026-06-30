package com.untangle.core.network.di

import com.untangle.core.network.UntangleNetworkDataSource
import com.untangle.core.network.retrofit.RetrofitUntangleNetwork
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Binds the default [UntangleNetworkDataSource] implementation.
 *
 * Default is the real [RetrofitUntangleNetwork]. There are no build flavors in
 * this stack, so to run against the in-memory fake
 * ([com.untangle.core.network.demo.DemoUntangleNetworkDataSource]) replace this
 * binding via a BuildConfig gate or a debug-only `@TestInstallIn` module.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataSourceModule {

    @Binds
    internal abstract fun bindsUntangleNetworkDataSource(
        impl: RetrofitUntangleNetwork,
    ): UntangleNetworkDataSource
}
