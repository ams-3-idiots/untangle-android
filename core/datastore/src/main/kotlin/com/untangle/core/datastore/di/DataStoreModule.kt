package com.untangle.core.datastore.di

import android.content.Context
import com.untangle.core.cache.StoreRecovery
import com.untangle.core.cache.CacheCleaner
import dagger.multibindings.IntoSet
import androidx.datastore.preferences.core.edit
import java.io.File
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataMigration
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
import java.io.IOException
import javax.inject.Qualifier
import javax.inject.Singleton

/** 옛 세션 토큰 키 파일(`core:auth` 마이그레이션 전용). 피처 키는 [com.untangle.core.datastore.KeyHandoff]로 넘겨주기만 한다. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UserDataStore

/** 계정보다 오래 사는 공유 설정 키 파일 — 아무도 지우지 않는다. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SettingsDataStore

/** 설치 수명 — 로그아웃도 계정 삭제도 지우지 않고, 앱 데이터 삭제로만 사라진다. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class InstallDataStore

/**
 * **수명 경계 = 파일 경계** — 계정 키를 지우는 쓰기가 계정보다 오래 사는 설정·설치 파일에 닿지 않는다.
 * 세 파일 전부 손상 핸들러를 단다(아래 [replaceCorruptedStore]).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {

    @Provides
    @Singleton
    @UserDataStore
    fun providesUserDataStore(
        @ApplicationContext context: Context,
        recovery: StoreRecovery,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = replaceCorruptedStore(),
        migrations = listOf(legacySessionCleanup(context)),
    ) {
        context.preferencesDataStoreFile("untangle_user").also(recovery::throwIfResetFailed)
    }

    @Provides
    @IntoSet
    fun providesLegacyUserCleaner(
        @ApplicationContext context: Context,
        @UserDataStore user: DataStore<Preferences>,
        recovery: StoreRecovery,
    ): CacheCleaner {
        val file = context.preferencesDataStoreFile("untangle_user")
        return recovery.cleaner(
            "untangle_user",
            listOf(file, File("${file.path}.tmp")),
            CacheCleaner { user.edit { it.clear() } },
        )
    }

    /**
     * 세션이 `untangle_session`에 따로 살던 시절의 잔재 정리.
     *
     * 그 파일이 남아 있다는 것은 이 설치가 병합 이전에 만들어졌다는 뜻이고, 그러면 토큰은 새
     * 스토어에 없는데 피드백 마커 같은 계정 키가 남아 이전 계정 상태를 물려받는다. 세션을 승계하지
     * 않으니 계정 상태도 승계하지 않는다.
     *
     * 신규 설치엔 그 파일이 없어 no-op이고, 한 번 돌면 파일을 지워 다시 돌지 않는다.
     * TODO: 내부 테스터 설치가 모두 갱신되면 삭제.
     */
    private fun legacySessionCleanup(context: Context) = object : DataMigration<Preferences> {

        private val legacyFile = context.preferencesDataStoreFile("untangle_session")

        override suspend fun shouldMigrate(currentData: Preferences): Boolean = legacyFile.exists()

        override suspend fun migrate(currentData: Preferences): Preferences = emptyPreferences()

        override suspend fun cleanUp() {
            legacyFile.delete()
        }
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

    @Provides
    @Singleton
    @InstallDataStore
    fun providesInstallDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = replaceCorruptedStore(),
    ) {
        context.preferencesDataStoreFile("untangle_install")
    }

    /**
     * 핸들러가 없으면 손상된 파일은 설치가 사라질 때까지 **모든** 읽기·쓰기에서 [CorruptionException]을
     * 던지고, 앱 데이터 삭제 말고는 회복 경로가 없다.
     * 파싱 도중 스트림이 던진 I/O 에러도 손상으로 오므로 그때는 비우지 않고 다시 던진다.
     */
    internal fun replaceCorruptedStore(replacement: Preferences = emptyPreferences()) =
        ReplaceFileCorruptionHandler<Preferences> { e ->
            if (e.cause?.cause is IOException) throw e
            replacement
        }
}
