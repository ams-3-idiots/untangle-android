package com.untangle.sync.data.local

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.datastore.KeyHandoff
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.SharedStore
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** 계정 수명 — 세션이 사라지면 `core:auth`가 [clear]로 파일을 비운다. */
@Singleton
internal class SyncPreferencesDataSource(private val dataStore: DataStore<Preferences>) : CacheCleaner {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(
        factory.create(FILE, KeyHandoff(SharedStore.User, setOf(LAST_SYNCED_ACCOUNT_ID, LAST_SYNC_SUCCESS_AT))),
    )

    /**
     * 서버 동기화에 마지막으로 성공한 계정; null = 이 기기에서 아직 성공한 적 없음. 실행을 시작할
     * 때 현재 계정과 비교해 다르면 동기화 상태를 비운다.
     */
    val lastSyncedAccountId: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNCED_ACCOUNT_ID] }
        .distinctUntilChanged()

    /** 두 값을 한 번의 `edit`으로 쓴다 — 계정만 바뀌고 시각이 옛 값인 중간 상태를 만들지 않는다. */
    suspend fun markTaskSyncSuccess(accountId: String, at: String) {
        dataStore.edit { prefs ->
            prefs[LAST_SYNCED_ACCOUNT_ID] = accountId
            // 마지막으로 동기화에 성공한 시각(UTC ISO-8601 밀리초). 기록만 하고 실행 여부를 가르지 않는다.
            prefs[LAST_SYNC_SUCCESS_AT] = at
        }
    }

    override suspend fun clear() {
        runCatching { dataStore.edit { prefs -> prefs.clear() } }
            .onFailure { Log.w("UntangleSync", "sync prefs wipe failed", it) }
    }

    private companion object {
        const val FILE = "untangle_sync"
        val LAST_SYNCED_ACCOUNT_ID = stringPreferencesKey("lastSyncedAccountId")
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }
}
