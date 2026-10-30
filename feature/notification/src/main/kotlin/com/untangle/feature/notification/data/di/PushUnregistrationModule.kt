package com.untangle.feature.notification.data.di

import com.untangle.core.auth.AccountDeletionPreparer
import com.untangle.feature.notification.PushUnregistration
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PushUnregistrationModule {

    @Binds
    @IntoSet
    abstract fun pushUnregistration(impl: PushUnregistration): AccountDeletionPreparer
}
