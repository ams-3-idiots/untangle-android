package com.untangle.core.auth.di

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import com.untangle.core.auth.AuthTokenRefresher
import com.untangle.core.auth.TokenMemoryCache
import com.untangle.core.auth.local.AUTH_FILE_NAME
import com.untangle.core.auth.local.AuthTokenStore
import com.untangle.core.auth.local.authDataStore
import com.untangle.core.auth.local.clearTokens
import com.untangle.core.auth.remote.AuthService
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.core.network.authenticator.TokenRefresher
import com.untangle.core.network.di.TokenProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.Multibinds
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * core:network엔 [TokenProvider]/[TokenRefresher] 기본 바인딩이 없다 — 이 모듈이 실 seam을 제공한다.
 * 둘 다 `@Singleton` 구현을 가리키므로 요청에 붙는 토큰과 갱신이 같은 캐시를 본다.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AuthModule {

    @Binds
    @Singleton
    abstract fun tokenRefresher(impl: AuthTokenRefresher): TokenRefresher

    /** 캐시가 곧 provider다 — 매 요청 읽히는 스냅샷이라 위임 어댑터를 따로 두지 않는다. */
    @Binds
    @Singleton
    abstract fun tokenProvider(impl: TokenMemoryCache): TokenProvider

    // 삭제 집합의 유일한 빈 집합 선언 — 다른 모듈은 더 두지 않는다(core/cache/CLAUDE.md).
    @Multibinds
    abstract fun cacheCleaners(): Set<CacheCleaner>
}

@Module
@InstallIn(SingletonComponent::class)
internal object AuthServiceModule {

    @Provides
    @Singleton
    fun providesAuthService(retrofit: Retrofit): AuthService = retrofit.create(AuthService::class.java)
}

/** `DataStore<Preferences>`를 그래프에 올리지 않는다 — 올리면 어느 모듈이든 토큰 파일을 주입받는다. */
@Module
@InstallIn(SingletonComponent::class)
internal object AuthTokenStoreModule {

    @Provides
    @Singleton
    fun providesStoreRecovery(@ApplicationContext context: Context): StoreRecovery =
        StoreRecovery(context.dataDir, File(context.noBackupFilesDir, "session-cleanup")).apply {
            recoverBeforeOpen()
        }

    @Provides
    @Singleton
    fun providesAuthTokenStore(
        @ApplicationContext context: Context,
        legacy: UserPreferencesDataSource,
        recovery: StoreRecovery,
    ): AuthTokenStore {
        val file = context.preferencesDataStoreFile(AUTH_FILE_NAME)
        val dataStore = authDataStore(legacy) {
            recovery.throwIfResetFailed(file)
            file
        }
        val legacyFile = context.preferencesDataStoreFile("untangle_user")
        val legacyCleaner = recovery.cleaner(
            "legacy_auth",
            listOf(legacyFile, File("${legacyFile.path}.tmp")),
            CacheCleaner { legacy.clearLegacySession() },
        )
        val cleaner = recovery.cleaner(
            AUTH_FILE_NAME,
            listOf(file, File("${file.path}.tmp")),
            CacheCleaner {
                legacyCleaner.clear()
                clearTokens(dataStore)
            },
        )
        return AuthTokenStore(dataStore, CacheCleaner { withContext(Dispatchers.IO) { cleaner.clear() } })
    }
}
