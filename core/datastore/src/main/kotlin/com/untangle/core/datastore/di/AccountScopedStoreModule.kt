package com.untangle.core.datastore.di

import com.untangle.core.datastore.AccountScopedStore
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
internal interface AccountScopedStoreModule {

    // 등록한 피처가 없어도 앱 초기화가 빈 집합을 주입받는다.
    @Multibinds
    fun accountScopedStores(): Set<AccountScopedStore>
}
