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

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SessionDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UserDataStore

/** `untangle_user`와 파일을 나눈 이유: 이 키들은 **계정보다 오래 산다** — 아무도 지우지 않는다. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SettingsDataStore

/** **수명 경계 = 파일 경계** — 로그아웃이 관심사를 통째로 비우면서 설정 파일은 건드리지 않는다. */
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
     * 핸들러가 없으면 손상된 파일은 설치가 사라질 때까지 **모든** 읽기·쓰기에서 [CorruptionException]을
     * 던지고, 앱 데이터 삭제 말고는 회복 경로가 없다.
     */
    private fun replaceCorruptedStore() =
        ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }
}
