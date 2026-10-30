package com.untangle.feature.notification.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.untangle.core.datastore.PreferencesStoreFactory
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 서버의 설치 id 는 계정별이다 — 다른 계정이 만든 id 는 쓰지 않고 그 계정의 것을 새로 만든다.
 * FCM 토큰이 지금 어느 계정 이름으로 살아 있는지도 여기 둔다 — 프로세스가 바뀌어도 다른 계정이 오면 먼저 지운다.
 * 단발 읽기는 `data` 를 그대로 쓴다 — `dataOrEmpty` 는 읽기 실패를 빈 값으로 바꿔 멀쩡한 id 를 새 UUID 로 덮어쓰고,
 * 토큰 소유 계정을 없는 것으로 읽어 지우기를 건너뛴다. 실패는 호출자가 기록하고 다음 보내는 때에 다시 읽는다.
 */
@Singleton
internal class InstallationIdStore(private val dataStore: DataStore<Preferences>) {

    @Inject
    constructor(factory: PreferencesStoreFactory) : this(factory.create(FILE))

    suspend fun idFor(accountId: String): String {
        val prefs = dataStore.data.first()
        val id = prefs[INSTALLATION_ID]
        return if (id != null && prefs[ACCOUNT_ID] == accountId) id else renew(accountId)
    }

    /** [accountId] 가 만든 설치 id. 다른 계정의 id 는 돌려주지 않는다 — 계정이 바뀐 뒤 옛 설치로 온 푸시를 가른다. */
    suspend fun currentId(accountId: String): String? {
        val prefs = dataStore.data.first()
        return prefs[INSTALLATION_ID]?.takeIf { prefs[ACCOUNT_ID] == accountId }
    }

    suspend fun renew(accountId: String): String {
        val id = UUID.randomUUID().toString()
        dataStore.edit { prefs ->
            prefs[INSTALLATION_ID] = id
            prefs[ACCOUNT_ID] = accountId
        }
        return id
    }

    /** 이 설치의 FCM 토큰이 살아 있는 계정 id. 없으면 토큰을 지웠거나 아직 만든 적이 없다. */
    suspend fun tokenOwner(): String? = dataStore.data.first()[TOKEN_OWNER]

    suspend fun setTokenOwner(accountId: String?) {
        dataStore.edit { prefs ->
            if (accountId == null) prefs.remove(TOKEN_OWNER) else prefs[TOKEN_OWNER] = accountId
        }
    }

    private companion object {
        const val FILE = "untangle_notification_installation"
        val INSTALLATION_ID = stringPreferencesKey("installationId")
        val ACCOUNT_ID = stringPreferencesKey("accountId")
        val TOKEN_OWNER = stringPreferencesKey("tokenOwner")
    }
}
