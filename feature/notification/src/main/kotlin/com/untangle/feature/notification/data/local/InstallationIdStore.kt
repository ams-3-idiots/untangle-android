package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import com.untangle.core.datastore.dataOrEmpty
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 서버의 설치 id 는 계정별이다 — 다른 계정이 만든 id 는 쓰지 않고 그 계정의 것을 새로 만든다.
 * FCM 토큰 삭제가 끝나지 않았다는 표지도 여기 둔다 — 프로세스가 바뀌어도 다음 실행이 이어서 지운다.
 */
@Singleton
internal class InstallationIdStore(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    suspend fun idFor(accountId: String): String {
        val prefs = dataStore.dataOrEmpty().first()
        val id = prefs[INSTALLATION_ID]
        return if (id != null && prefs[ACCOUNT_ID] == accountId) id else renew(accountId)
    }

    suspend fun currentId(): String? = dataStore.dataOrEmpty().first()[INSTALLATION_ID]

    suspend fun renew(accountId: String): String {
        val id = UUID.randomUUID().toString()
        dataStore.edit { prefs ->
            prefs[INSTALLATION_ID] = id
            prefs[ACCOUNT_ID] = accountId
        }
        return id
    }

    suspend fun isTokenDeletePending(): Boolean = dataStore.dataOrEmpty().first()[TOKEN_DELETE_PENDING] == true

    suspend fun setTokenDeletePending(pending: Boolean) {
        dataStore.edit { prefs -> prefs[TOKEN_DELETE_PENDING] = pending }
    }

    private companion object {
        const val FILE = "untangle_notification_installation"
        val INSTALLATION_ID = stringPreferencesKey("installationId")
        val ACCOUNT_ID = stringPreferencesKey("accountId")
        val TOKEN_DELETE_PENDING = booleanPreferencesKey("tokenDeletePending")
    }
}
