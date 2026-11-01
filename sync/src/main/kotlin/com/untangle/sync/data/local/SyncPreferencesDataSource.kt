package com.untangle.sync.data.local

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

    suspend fun markSyncedAccount(accountId: String) {
        dataStore.edit { prefs -> prefs[LAST_SYNCED_ACCOUNT_ID] = accountId }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private companion object {
        const val FILE = "untangle_sync"
        val LAST_SYNCED_ACCOUNT_ID = stringPreferencesKey("lastSyncedAccountId")
        // 공용 파일에 남은 값을 비우려고 넘겨받기만 하고 읽지 않는다. 성공 시각은 `SyncStatusPreferencesDataSource`가 갖는다.
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }
}
