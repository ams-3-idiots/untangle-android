package com.untangle.core.datastore.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** 동기화 결과 가운데 쓰는 모듈(`:sync`)과 읽는 모듈(`feature:notification`)이 다른 것. */
@Singleton
class SyncStatusPreferencesDataSource(private val dataStore: DataStore<Preferences>) {

    @Inject
    internal constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    /** 이 기기의 할 일 변경을 서버에 모두 반영했다고 확인한 마지막 시각(UTC ISO 밀리초). 없으면 null. */
    val lastSyncSuccessAt: Flow<String?> = dataStore.dataOrEmpty()
        .map { prefs -> prefs[LAST_SYNC_SUCCESS_AT] }
        .distinctUntilChanged()

    /** 실행·flush가 끝난 뒤 미전송 할 일이 없을 때만 부른다. */
    suspend fun recordSyncSucceeded(at: String) {
        dataStore.edit { prefs -> prefs[LAST_SYNC_SUCCESS_AT] = at }
    }

    suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private companion object {
        const val FILE = "untangle_sync_status"
        val LAST_SYNC_SUCCESS_AT = stringPreferencesKey("lastSyncSuccessAt")
    }
}
